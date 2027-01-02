package org.sopt.aepisode.script.infrastructure;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.sopt.aepisode.script.service.ScriptGenerationService;

class ScriptGenerationWorkerTest {

	private static final ValidatorFactory VALIDATORS = Validation.buildDefaultValidatorFactory();

	private final ScriptGenerationService service = mock(ScriptGenerationService.class);
	private final ScriptGenerationWorker worker = new ScriptGenerationWorker(service, VALIDATORS.getValidator());

	@AfterAll
	static void closeValidatorFactory() {
		VALIDATORS.close();
	}

	@Test
	void 같은_메시지를_다시_받아도_매번_도메인에_처리를_위임한다() {
		ScriptGenerationMessage message = ScriptGenerationMessage.of(1L);

		worker.handle(message);
		worker.handle(message);

		verify(service, times(2)).generate(1L);
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(longs = {-1, 0})
	void 대본_ID가_유효하지_않으면_서비스를_호출하지_않고_예외를_던진다(Long scriptId) {
		assertThatThrownBy(() -> worker.handle(ScriptGenerationMessage.of(scriptId)))
				.isInstanceOf(ConstraintViolationException.class);

		verifyNoInteractions(service);
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"", "STORY_PRODUCTION", "script_generation"})
	void 작업_종류가_유효하지_않으면_서비스를_호출하지_않고_예외를_던진다(String jobType) {
		assertThatThrownBy(() -> worker.handle(new ScriptGenerationMessage(jobType, 1L)))
				.isInstanceOf(ConstraintViolationException.class);

		verifyNoInteractions(service);
	}

	@Test
	void 생성_서비스가_던진_예외를_그대로_전파한다() {
		RuntimeException failure = new IllegalStateException();
		doThrow(failure).when(service).generate(1L);

		assertThatThrownBy(() -> worker.handle(ScriptGenerationMessage.of(1L))).isSameAs(failure);
		verify(service).generate(1L);
	}
}
