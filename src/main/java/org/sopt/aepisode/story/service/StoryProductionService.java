package org.sopt.aepisode.story.service;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.sopt.aepisode.consent.service.ConsentService;
import org.sopt.aepisode.global.ai.service.AiSwitch;
import org.sopt.aepisode.star.service.StarService;
import org.sopt.aepisode.story.domain.ProductionFailureCode;
import org.sopt.aepisode.story.dto.response.CreateStoryResponse;
import org.springframework.stereotype.Service;

// 접수를 커밋한 뒤 Worker에 맡겨야 하므로 이 클래스에는 트랜잭션을 걸지 않는다.
@Slf4j
@Service
@RequiredArgsConstructor
public class StoryProductionService {

    private final StoryProductionStore storyProductionStore;
    private final StoryProductionRequester storyProductionRequester;
    private final AiSwitch aiSwitch;
    private final ConsentService consentService;
    private final StarService starService;

    public CreateStoryResponse createStory(Long guardianId, UUID idempotencyKey, Long scriptId) {
        // 다시 온 요청은 새 작업이 아니다. 다른 확인보다 먼저 봐야 AI가 꺼졌거나 별이 없어도 처음 결과를 준다.
        AcceptedProduction accepted = storyProductionStore.findAccepted(guardianId, idempotencyKey, scriptId)
                .orElseGet(() -> accept(guardianId, idempotencyKey, scriptId));
        return CreateStoryResponse.accepted(accepted.storyId(), starService.getStars(guardianId).balance());
    }

    private AcceptedProduction accept(Long guardianId, UUID idempotencyKey, Long scriptId) {
        aiSwitch.checkEnabled();
        consentService.checkExternalAiConsent(guardianId);
        AcceptedProduction accepted = storyProductionStore.accept(guardianId, idempotencyKey, scriptId);
        if (accepted.created()) {
            requestProduction(accepted.productionId());
        }
        return accepted;
    }

    // Worker와 연결되는 곳이다. 커밋 전에 맡기면 Worker가 아직 없는 제작을 찾을 수 있다.
    // TODO: 커밋한 뒤 맡기기 전에 서버가 꺼지거나, 맡기지 못한 데다 실패 저장까지 안 되면 별을 쓴 채 제작 중으로 남는다.
    //  오래 멈춘 제작을 찾아 처리하는 기능이 필요하다.
    private void requestProduction(Long productionId) {
        try {
            storyProductionRequester.request(productionId);
        } catch (RuntimeException exception) {
            log.error("Story production request failed: productionId={} ({})",
                    productionId, exception.getClass().getSimpleName());
            storyProductionStore.fail(productionId, ProductionFailureCode.REQUEST_FAILED);
        }
    }
}
