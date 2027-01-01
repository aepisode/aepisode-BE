package org.sopt.aepisode.script.infrastructure;

import io.awspring.cloud.sqs.annotation.SqsListener;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.script.service.ScriptGenerationService;

@RequiredArgsConstructor
public class ScriptGenerationWorker {

	private final ScriptGenerationService scriptGenerationService;
	private final Validator validator;

	@SqsListener("${script.generation-queue}")
	public void handle(ScriptGenerationMessage message) {
		var violations = validator.validate(message);
		if (!violations.isEmpty()) {
			throw new ConstraintViolationException(violations);
		}

		// 정상 반환할 때만 메시지가 승인되도록 생성 중 발생한 예외는 리스너 컨테이너에 전파한다.
		scriptGenerationService.generate(message.scriptId());
	}
}
