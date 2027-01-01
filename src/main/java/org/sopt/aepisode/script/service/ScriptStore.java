package org.sopt.aepisode.script.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.script.config.ScriptProperties;
import org.sopt.aepisode.script.domain.Script;
import org.sopt.aepisode.script.domain.ScriptContent;
import org.sopt.aepisode.script.domain.ScriptDailyUsage;
import org.sopt.aepisode.script.domain.ScriptFailReason;
import org.sopt.aepisode.script.domain.ScriptStatus;
import org.sopt.aepisode.script.exception.ScriptErrorCode;
import org.sopt.aepisode.script.repository.ScriptDailyUsageRepository;
import org.sopt.aepisode.script.repository.ScriptRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 대본 상태를 바꾸는 짧은 트랜잭션만 모은다.
// AI를 부르는 서비스와 나눠야 AI 응답을 기다리는 동안 DB 연결을 붙잡지 않는다.
@Service
@RequiredArgsConstructor
public class ScriptStore {

	private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

	private final ScriptRepository scriptRepository;
	private final ScriptDailyUsageRepository scriptDailyUsageRepository;
	private final EntityManager entityManager;
	private final ScriptProperties properties;

	@Transactional(readOnly = true)
	public Optional<Script> findByRequestKey(Long guardianId, String requestKey) {
		return scriptRepository.findByGuardianIdAndRequestKey(guardianId, requestKey);
	}

	@Transactional
	public Script get(Long guardianId, Long scriptId) {
		// 보관 기간이 지난 대본은 아직 지워지지 않았어도 없는 대본으로 답한다.
		Script script = scriptRepository.findByIdAndGuardianId(scriptId, guardianId)
				.filter(found -> !found.isExpired())
				.orElseThrow(() -> new BusinessException(ScriptErrorCode.SCRIPT_NOT_FOUND));
		return failIfStuck(script);
	}

	// 다른 대본이 완성되면서 이 대본이 지워지지 않도록, 동화 접수가 끝날 때까지 잠근다.
	// 이미 지워졌다면 없는 대본으로 답하므로 내용이 빠진 채 접수되지 않는다.
	@Transactional(propagation = Propagation.MANDATORY)
	public ScriptForStory lockForStory(Long guardianId, Long scriptId) {
		return scriptRepository.findForUpdateByIdAndGuardianId(scriptId, guardianId)
				.filter(script -> !script.isExpired())
				.map(ScriptForStory::from)
				.orElseThrow(() -> new BusinessException(ScriptErrorCode.SCRIPT_NOT_FOUND));
	}

	@Transactional
	public void checkCanCreate(Long guardianId) {
		boolean generating = scriptRepository.findByGuardianIdAndStatus(guardianId, ScriptStatus.GENERATING)
				.map(script -> failIfStuck(script).isGenerating())
				.orElse(false);
		if (generating) {
			throw new BusinessException(ScriptErrorCode.ALREADY_GENERATING);
		}
		checkDailyLimit(guardianId, LocalDate.now(KOREA));
	}

	@Transactional
	public Script create(Long guardianId, String requestKey, String worry) {
		Script script = scriptRepository.saveAndFlush(new Script(guardianId, requestKey, worry));
		// 고민을 확인하는 사이 다른 대본이 완성돼 횟수를 다 썼을 수 있다.
		// 저장에 성공했다면 만드는 중인 다른 대본이 없으므로, 이 뒤로는 횟수가 늘지 않는다.
		// 저장 직후 자정이 지나도 차감할 날과 같은 날을 확인하도록 접수한 날을 쓴다.
		checkDailyLimit(guardianId, koreanDate(script.getCreatedAt()));
		return script;
	}

	private void checkDailyLimit(Long guardianId, LocalDate usageDate) {
		int usedCount = scriptDailyUsageRepository.findByGuardianIdAndUsageDate(guardianId, usageDate)
				.map(ScriptDailyUsage::getGenerationCount)
				.orElse(0);
		if (usedCount >= properties.dailyLimit()) {
			throw new BusinessException(ScriptErrorCode.DAILY_LIMIT_EXCEEDED);
		}
	}

	// 이미 시작했거나 끝난 작업이면 비어 있다. 줄을 잠그고 확인해서, 같은 메시지가 동시에 두 번 와도 AI를 한 번만 부른다.
	@Transactional
	public Optional<Script> start(Long scriptId) {
		Optional<Script> waiting = findGeneratingForUpdate(scriptId).filter(script -> script.getStartedAt() == null);
		if (waiting.isEmpty()) {
			return Optional.empty();
		}
		Script script = waiting.get();
		// 너무 오래 기다린 대본은 부모가 이미 떠났을 수 있어, 비용을 쓰지 않고 실패로 끝낸다.
		if (isStuck(script)) {
			script.fail(ScriptFailReason.AI_ERROR);
			return Optional.empty();
		}
		script.start();
		return waiting;
	}

	// 완성 저장, 횟수 차감, 이전 대본 삭제는 함께 성공하거나 함께 취소돼야 한다.
	@Transactional
	public void complete(Long scriptId, ScriptContent content) {
		Optional<Script> generating = findGeneratingForUpdate(scriptId);
		if (generating.isEmpty()) {
			return;
		}
		Script script = generating.get();
		script.complete(content);
		scriptRepository.flush();
		// 자정을 넘겨 완성돼도, 횟수를 확인한 날인 접수한 날에서 차감한다.
		scriptDailyUsageRepository.increase(script.getGuardianId(), koreanDate(script.getCreatedAt()));
		scriptRepository.deleteOthers(script.getGuardianId(), scriptId);
	}

	@Transactional
	public void fail(Long scriptId, ScriptFailReason failReason) {
		findGeneratingForUpdate(scriptId).ifPresent(script -> script.fail(failReason));
	}

	private Optional<Script> findGeneratingForUpdate(Long scriptId) {
		return scriptRepository.findForUpdateById(scriptId).filter(Script::isGenerating);
	}

	// 서버가 꺼지면 대본이 GENERATING으로 남아 새 대본을 만들 수 없다. 제한 시간이 지난 대본은 실패로 바꾼다.
	private Script failIfStuck(Script script) {
		if (!script.isGenerating() || !isStuck(script)) {
			return script;
		}
		// 그 사이 완성됐을 수 있다. 조회 메서드로 다시 읽으면 처음 읽은 값이 그대로 나와서, refresh로 잠그고 새로 읽는다.
		entityManager.refresh(script, LockModeType.PESSIMISTIC_WRITE);
		// 기다리던 작업이 그 사이 시작됐을 수도 있어 시간도 다시 확인한다.
		if (script.isGenerating() && isStuck(script)) {
			script.fail(ScriptFailReason.AI_ERROR);
		}
		return script;
	}

	private boolean isStuck(Script script) {
		// 줄을 서다 늦게 시작한 대본을 만드는 도중에 실패로 바꾸지 않도록, 시작한 뒤에는 시작 시각부터 센다.
		if (script.getStartedAt() != null) {
			return script.getStartedAt().plus(properties.generationTimeout()).isBefore(Instant.now());
		}
		return script.getCreatedAt().plus(properties.waitingTimeout()).isBefore(LocalDateTime.now());
	}

	private LocalDate koreanDate(LocalDateTime dateTime) {
		return dateTime.atZone(ZoneId.systemDefault()).withZoneSameInstant(KOREA).toLocalDate();
	}
}
