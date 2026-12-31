package org.sopt.aepisode.script.service;

import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.exception.ConstraintViolationException;
import org.sopt.aepisode.child.service.ChildService;
import org.sopt.aepisode.consent.service.ConsentService;
import org.sopt.aepisode.global.ai.service.AiSwitch;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.script.domain.Script;
import org.sopt.aepisode.script.domain.ScriptFailReason;
import org.sopt.aepisode.script.dto.CreateScriptResponse;
import org.sopt.aepisode.script.dto.ScriptResponse;
import org.sopt.aepisode.script.exception.ScriptAiException;
import org.sopt.aepisode.script.exception.ScriptErrorCode;
import org.sopt.aepisode.star.service.StarService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

// 고민 확인에서 AI를 부르므로 이 클래스에는 트랜잭션을 걸지 않는다.
@Slf4j
@Service
@RequiredArgsConstructor
public class ScriptService {

	// 한 사람이 만드는 중인 대본을 하나로 제한하는 DB 인덱스다.
	private static final String ONE_GENERATING_INDEX = "uq_generating_script";

	private final ScriptStore scriptStore;
	private final AiSwitch aiSwitch;
	private final ConsentService consentService;
	private final StarService starService;
	private final ChildService childService;
	private final WorryCheckLimiter worryCheckLimiter;
	private final ContentSafetyChecker contentSafetyChecker;
	private final ScriptGenerationRequester scriptGenerationRequester;

	public CreateScriptResponse createScript(Long guardianId, UUID idempotencyKey, String requestedWorry) {
		String requestKey = idempotencyKey.toString();
		// 다시 온 요청은 새 작업이 아니다. 다른 확인보다 먼저 봐야 AI가 꺼졌거나 횟수를 다 써도 처음 결과를 준다.
		Optional<CreateScriptResponse> accepted = findAccepted(guardianId, requestKey);
		if (accepted.isPresent()) {
			return accepted.get();
		}

		String worry = WorryValidator.removeNul(requestedWorry);
		WorryValidator.validate(worry);
		aiSwitch.checkEnabled();
		consentService.checkExternalAiConsent(guardianId);
		starService.checkHasStar(guardianId);
		childService.getProfile(guardianId);
		try {
			scriptStore.checkCanCreate(guardianId);
		} catch (BusinessException exception) {
			// 위에서 키를 찾은 직후 같은 요청이 저장됐을 수 있다. 그러면 거부하지 않고 그 결과를 준다.
			return findAccepted(guardianId, requestKey).orElseThrow(() -> exception);
		}
		// 비용이 드는 AI 확인은 다른 조건을 모두 통과한 뒤 마지막에 한다.
		worryCheckLimiter.acquire(guardianId);
		checkWorryIsSafe(worry);

		Script script;
		try {
			script = scriptStore.create(guardianId, requestKey, worry);
		} catch (DataIntegrityViolationException exception) {
			// 동시에 온 요청이 먼저 저장했다. 같은 요청이면 그 결과를 주고, 다른 요청이면 만드는 중으로 답한다.
			return findAccepted(guardianId, requestKey).orElseThrow(() -> isAlreadyGenerating(exception)
					? new BusinessException(ScriptErrorCode.ALREADY_GENERATING)
					: exception);
		}
		requestGeneration(script.getId());
		return CreateScriptResponse.accepted(script.getId());
	}

	public ScriptResponse getScript(Long guardianId, Long scriptId) {
		return ScriptResponse.from(scriptStore.get(guardianId, scriptId));
	}

	private Optional<CreateScriptResponse> findAccepted(Long guardianId, String requestKey) {
		return scriptStore.findByRequestKey(guardianId, requestKey)
				.map(script -> CreateScriptResponse.accepted(script.getId()));
	}

	private boolean isAlreadyGenerating(DataIntegrityViolationException exception) {
		return exception.getCause() instanceof ConstraintViolationException violation
				&& ONE_GENERATING_INDEX.equals(violation.getConstraintName());
	}

	private void checkWorryIsSafe(String worry) {
		boolean safe;
		try {
			safe = contentSafetyChecker.isSafeWorry(worry);
		} catch (ScriptAiException exception) {
			log.warn("Worry safety check failed: {}", exception.getMessage());
			throw new BusinessException(ScriptErrorCode.WORRY_CHECK_FAILED);
		}
		if (!safe) {
			throw new BusinessException(ScriptErrorCode.UNSAFE_WORRY);
		}
	}

	private void requestGeneration(Long scriptId) {
		try {
			scriptGenerationRequester.request(scriptId);
		} catch (RuntimeException exception) {
			// 접수는 이미 저장됐다. 그대로 두면 계속 만드는 중으로 보이므로 실패로 바꾼다.
			log.error("Script generation request failed: scriptId={} ({})",
					scriptId, exception.getClass().getSimpleName());
			scriptStore.fail(scriptId, ScriptFailReason.AI_ERROR);
		}
	}
}
