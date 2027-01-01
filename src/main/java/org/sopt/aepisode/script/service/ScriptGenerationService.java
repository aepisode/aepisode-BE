package org.sopt.aepisode.script.service;

import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Optional;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.sopt.aepisode.child.service.ChildService;
import org.sopt.aepisode.global.ai.exception.AiDisabledException;
import org.sopt.aepisode.global.ai.service.AiSwitch;
import org.sopt.aepisode.script.domain.Script;
import org.sopt.aepisode.script.domain.ScriptContent;
import org.sopt.aepisode.script.domain.ScriptFailReason;
import org.sopt.aepisode.script.exception.ScriptAiException;
import org.sopt.aepisode.script.exception.UnsafeScriptException;
import org.springframework.stereotype.Service;

// 대본 하나를 끝까지 만든다. Worker가 부르는 곳이라 HTTP 요청 정보에 기대지 않는다.
@Slf4j
@Service
@RequiredArgsConstructor
public class ScriptGenerationService {

	private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");
	private static final int MAX_ATTEMPTS = 2;

	private final ScriptStore scriptStore;
	private final AiSwitch aiSwitch;
	private final ChildService childService;
	private final ScriptWriter scriptWriter;
	private final ContentSafetyChecker contentSafetyChecker;

	// 시작한 뒤 서버가 꺼지면 같은 메시지가 다시 와도 이어서 만들지 않는다. 이미 부른 AI 비용을 또 쓸 수 있어서다.
	// 멈춘 대본은 제한 시간이 지나면 ScriptStore가 실패로 바꾸고, 부모가 다시 요청한다.
	public void generate(Long scriptId) {
		Optional<Script> started = scriptStore.start(scriptId);
		if (started.isEmpty()) {
			log.info("Script generation skipped: scriptId={}", scriptId);
			return;
		}
		try {
			ScriptContent content = writeScript(started.get());
			// 마지막 AI 응답을 기다리는 동안 AI를 껐어도 완성하지 않는다.
			aiSwitch.checkEnabled();
			scriptStore.complete(scriptId, content);
		} catch (UnsafeScriptException exception) {
			fail(scriptId, ScriptFailReason.UNSAFE_CONTENT, exception);
		} catch (RuntimeException exception) {
			fail(scriptId, ScriptFailReason.AI_ERROR, exception);
		}
	}

	private ScriptContent writeScript(Script script) {
		ScriptPrompt prompt = ScriptPrompt.of(
				childService.getProfile(script.getGuardianId()), script.getWorry(), YearMonth.now(KOREA));
		// 단계마다 따로 다시 시도한다. 검수만 실패했을 때 초안부터 다시 쓰면 비용이 두 배가 된다.
		String draft = withRetry(() -> scriptWriter.write(prompt));
		ScriptContent content = withRetry(() -> scriptWriter.review(prompt, draft));
		if (!withRetry(() -> contentSafetyChecker.isSafeScript(content))) {
			throw new UnsafeScriptException();
		}
		return content;
	}

	// AI를 껐거나(AiDisabledException) 다시 해도 같은 오류면 재시도하지 않는다.
	private <T> T withRetry(Supplier<T> step) {
		for (int attempt = 1; ; attempt++) {
			try {
				return step.get();
			} catch (ScriptAiException exception) {
				if (!exception.isRetryable() || attempt == MAX_ATTEMPTS) {
					throw exception;
				}
				log.warn("Script generation step retried: {}", exception.getMessage());
				waitBeforeRetry(exception);
			}
		}
	}

	private void waitBeforeRetry(ScriptAiException exception) {
		try {
			Thread.sleep(exception.getRetryDelay());
		} catch (InterruptedException interrupted) {
			// 서버가 꺼지는 중이므로 다시 부르지 않고 실패로 끝낸다.
			// 중단 표시를 다시 켜면 DB 연결을 얻지 못해 실패도 저장할 수 없으므로 켜지 않는다.
			throw exception;
		}
	}

	private void fail(Long scriptId, ScriptFailReason reason, RuntimeException exception) {
		// 예외 내용에 대본이 섞일 수 있어 종류만 남긴다. 직접 만든 예외의 메시지만 안전하다.
		String detail = exception instanceof ScriptAiException || exception instanceof AiDisabledException
				? exception.getMessage() : exception.getClass().getSimpleName();
		log.warn("Script generation failed: scriptId={} reason={} ({})", scriptId, reason, detail);
		scriptStore.fail(scriptId, reason);
	}
}
