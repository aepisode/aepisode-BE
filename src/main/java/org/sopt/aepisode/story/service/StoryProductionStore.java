package org.sopt.aepisode.story.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.global.exception.CommonErrorCode;
import org.sopt.aepisode.guardian.service.GuardianService;
import org.sopt.aepisode.script.domain.ScriptContent;
import org.sopt.aepisode.script.service.ScriptForStory;
import org.sopt.aepisode.script.service.ScriptStore;
import org.sopt.aepisode.star.service.StarService;
import org.sopt.aepisode.story.domain.Production;
import org.sopt.aepisode.story.domain.ProductionFailureCode;
import org.sopt.aepisode.story.domain.Story;
import org.sopt.aepisode.story.domain.StoryStatus;
import org.sopt.aepisode.story.exception.StoryErrorCode;
import org.sopt.aepisode.story.repository.ProductionRepository;
import org.sopt.aepisode.story.repository.StoryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 제작 상태와 별을 함께 바꾸는 짧은 트랜잭션만 모은다.
// 두 메서드 모두 보호자 행을 가장 먼저 잠근다. 순서가 다르면 서로 기다리다 멈출 수 있다.
@Service
@RequiredArgsConstructor
public class StoryProductionStore {

    private static final List<StoryStatus> ACTIVE_STATUSES =
            List.of(StoryStatus.CHECKING, StoryStatus.PENDING, StoryStatus.PROCESSING);

    private final StoryRepository storyRepository;
    private final ProductionRepository productionRepository;
    private final StoryContentStore storyContentStore;
    private final GuardianService guardianService;
    private final ScriptStore scriptStore;
    private final StarService starService;

    @Transactional(readOnly = true)
    public Optional<AcceptedProduction> findAccepted(Long guardianId, UUID idempotencyKey, Long scriptId) {
        return productionRepository.findByRequestKey(requestKey(guardianId, idempotencyKey))
                .map(production -> {
                    // 키를 잘못 다시 쓴 요청에 다른 동화를 돌려주면 앱이 엉뚱한 동화를 기다린다.
                    if (!scriptId.equals(production.getScriptId())) {
                        throw new BusinessException(CommonErrorCode.INVALID_INPUT);
                    }
                    return new AcceptedProduction(production.getId(), production.getStoryId(), false);
                });
    }

    // 확인, 동화 저장, 별 차감은 함께 성공하거나 함께 취소돼야 한다.
    @Transactional
    public AcceptedProduction accept(Long guardianId, UUID idempotencyKey, Long scriptId) {
        lockGuardian(guardianId);
        // 잠금을 기다리는 사이 같은 요청이 먼저 접수됐을 수 있다.
        Optional<AcceptedProduction> accepted = findAccepted(guardianId, idempotencyKey, scriptId);
        if (accepted.isPresent()) {
            return accepted.get();
        }

        ScriptForStory script = scriptStore.lockForStory(guardianId, scriptId);
        if (!script.ready()) {
            throw new BusinessException(StoryErrorCode.SCRIPT_NOT_READY);
        }
        // 대본 수정 기능을 만들 때, 고친 대본은 여기서 바로 차감하지 않고 CHECKING으로 접수해야 한다.
        // 실패한 동화를 고친 대본으로 다시 만들면 저장된 제목과 장면도 함께 바꿔야 한다.
        if (storyRepository.existsByOwnerIdAndStatusIn(guardianId, ACTIVE_STATUSES)) {
            throw new BusinessException(StoryErrorCode.ALREADY_PRODUCING);
        }
        Story story = startStory(guardianId, scriptId, script.content());
        Production production = productionRepository.save(new Production(
                story.getId(), requestKey(guardianId, idempotencyKey), scriptId, script.content()));
        starService.use(guardianId, production.getId());
        return new AcceptedProduction(production.getId(), story.getId(), true);
    }

    // 실패 저장과 별 반환을 나누면, 그 사이 다시 요청했을 때 별을 돌려받기 전에 또 쓰게 된다.
    @Transactional
    public void fail(Long productionId, ProductionFailureCode failureCode) {
        // 별이 다른 보호자에게 가지 않도록 주인은 저장된 제작에서 찾는다.
        // 잠그기 전에 제작이나 동화를 읽어 두면 잠근 뒤에도 예전 상태가 나와 별을 두 번 돌려줄 수 있어, 주인 ID만 조회한다.
        Long guardianId = storyRepository.findOwnerIdByProductionId(productionId).orElseThrow();
        lockGuardian(guardianId);
        Production production = productionRepository.findById(productionId).orElseThrow();
        // 이미 끝난 제작의 별을 다시 돌려주지 않는다.
        if (!production.isProcessing()) {
            return;
        }
        production.fail(failureCode);
        storyRepository.findById(production.getStoryId()).orElseThrow().fail();
        starService.refund(guardianId, productionId);
    }

    // 실패한 대본은 같은 동화로 다시 만든다. 장면을 그대로 둬야 이미 만든 그림과 음성을 다시 쓸 수 있다.
    private Story startStory(Long guardianId, Long scriptId, ScriptContent content) {
        Optional<Story> existing = storyRepository.findByScriptId(scriptId);
        if (existing.isPresent()) {
            Story story = existing.get();
            if (story.isCompleted()) {
                throw new BusinessException(StoryErrorCode.ALREADY_COMPLETED);
            }
            story.restart();
            return story;
        }
        Story story = storyRepository.save(Story.personal(guardianId, scriptId, content.title()));
        storyContentStore.save(story.getId(), content);
        return story;
    }

    private void lockGuardian(Long guardianId) {
        if (!guardianService.lockActiveGuardian(guardianId)) {
            throw new BusinessException(AuthErrorCode.INVALID_LOGIN);
        }
    }

    // DB에서 키는 전체에서 하나뿐이다. 보호자를 함께 적어 다른 보호자의 키와 겹치지 않게 한다.
    private String requestKey(Long guardianId, UUID idempotencyKey) {
        return guardianId + ":" + idempotencyKey;
    }
}
