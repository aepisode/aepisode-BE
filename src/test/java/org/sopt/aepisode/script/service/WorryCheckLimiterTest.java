package org.sopt.aepisode.script.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.script.config.ScriptProperties;
import org.sopt.aepisode.script.config.ScriptProperties.AiModel;

class WorryCheckLimiterTest {

	private static final Instant NOW = Instant.parse("2027-01-01T00:00:00Z");
	private static final AiModel MODEL = new AiModel("test", "low", Duration.ofSeconds(1));

	private final WorryCheckLimiter limiter = new WorryCheckLimiter(
			new ScriptProperties(5, 5, Duration.ofMinutes(10), Duration.ofMinutes(20), MODEL, MODEL));

	@Test
	void 한_사람이_1분에_5번을_넘으면_거부하고_다른_사람은_막지_않는다() {
		acquireFiveTimes();

		assertThatThrownBy(() -> limiter.acquire(1L, NOW.plusSeconds(59))).isInstanceOf(BusinessException.class);
		assertThatCode(() -> limiter.acquire(2L, NOW)).doesNotThrowAnyException();
	}

	@Test
	void 마지막_확인에서_1분이_지나면_다시_요청할_수_있다() {
		acquireFiveTimes();

		assertThatCode(() -> limiter.acquire(1L, NOW.plusSeconds(60))).doesNotThrowAnyException();
	}

	private void acquireFiveTimes() {
		for (int count = 0; count < 5; count++) {
			limiter.acquire(1L, NOW);
		}
	}
}
