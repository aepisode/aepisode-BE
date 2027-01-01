package org.sopt.aepisode.script.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.YearMonth;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sopt.aepisode.child.domain.Gender;
import org.sopt.aepisode.child.service.ChildProfile;
import org.sopt.aepisode.child.service.ChildService;
import org.sopt.aepisode.global.ai.exception.AiDisabledException;
import org.sopt.aepisode.global.ai.service.AiSwitch;
import org.sopt.aepisode.script.ScriptFixtures;
import org.sopt.aepisode.script.domain.Script;
import org.sopt.aepisode.script.domain.ScriptContent;
import org.sopt.aepisode.script.domain.ScriptFailReason;
import org.sopt.aepisode.script.exception.ScriptAiException;

class ScriptGenerationServiceTest {

	private static final Long SCRIPT_ID = 1L;
	private static final ScriptContent CONTENT = ScriptFixtures.content();

	private final ScriptStore scriptStore = mock(ScriptStore.class);
	private final AiSwitch aiSwitch = mock(AiSwitch.class);
	private final ChildService childService = mock(ChildService.class);
	private final ScriptWriter scriptWriter = mock(ScriptWriter.class);
	private final ContentSafetyChecker safetyChecker = mock(ContentSafetyChecker.class);
	private final ScriptGenerationService service =
			new ScriptGenerationService(scriptStore, aiSwitch, childService, scriptWriter, safetyChecker);

	@BeforeEach
	void setUp() {
		when(scriptStore.start(SCRIPT_ID)).thenReturn(Optional.of(new Script(10L, "key", "양치를 싫어해요")));
		when(childService.getProfile(10L))
				.thenReturn(new ChildProfile("솔이", YearMonth.of(2022, 1), Gender.FEMALE));
		when(scriptWriter.write(any())).thenReturn("초안");
		when(scriptWriter.review(any(), any())).thenReturn(CONTENT);
		when(safetyChecker.isSafeScript(CONTENT)).thenReturn(true);
	}

	@Test
	void 쓰기와_검수와_안전_확인을_통과하면_완성으로_저장한다() {
		service.generate(SCRIPT_ID);

		verify(scriptStore).complete(SCRIPT_ID, CONTENT);
		verify(scriptStore, never()).fail(any(), any());
	}

	@Test
	void 이미_시작한_작업이면_AI를_부르지_않는다() {
		when(scriptStore.start(SCRIPT_ID)).thenReturn(Optional.empty());

		service.generate(SCRIPT_ID);

		verifyNoInteractions(scriptWriter, safetyChecker);
	}

	@Test
	void 검수만_실패하면_초안은_두고_검수만_다시_한다() {
		when(scriptWriter.review(any(), any()))
				.thenThrow(new ScriptAiException("형식 오류", true)).thenReturn(CONTENT);

		service.generate(SCRIPT_ID);

		verify(scriptWriter, times(1)).write(any());
		verify(scriptWriter, times(2)).review(any(), any());
		verify(scriptStore).complete(SCRIPT_ID, CONTENT);
	}

	@Test
	void 두_번_모두_실패하면_더_시도하지_않고_AI_오류로_끝낸다() {
		when(scriptWriter.write(any())).thenThrow(new ScriptAiException("시간 초과", true));

		service.generate(SCRIPT_ID);

		verify(scriptWriter, times(2)).write(any());
		verify(scriptStore).fail(SCRIPT_ID, ScriptFailReason.AI_ERROR);
	}

	@Test
	void 기다리라는_오류면_그만큼_기다린_뒤_다시_시도한다() {
		when(scriptWriter.write(any()))
				.thenThrow(new ScriptAiException("요청이 많음", true, Duration.ofMillis(200))).thenReturn("초안");

		long startedAt = System.nanoTime();
		service.generate(SCRIPT_ID);

		assertThat(Duration.ofNanos(System.nanoTime() - startedAt)).isGreaterThanOrEqualTo(Duration.ofMillis(200));
		verify(scriptStore).complete(SCRIPT_ID, CONTENT);
	}

	@Test
	void 기다리는_동안_서버가_꺼지면_다시_부르지_않고_실패로_끝낸다() {
		when(scriptWriter.write(any())).thenThrow(new ScriptAiException("요청이 많음", true, Duration.ofSeconds(20)));

		Thread.currentThread().interrupt();
		service.generate(SCRIPT_ID);

		// 중단 표시가 남으면 실패를 저장할 DB 연결을 얻지 못한다.
		assertThat(Thread.interrupted()).isFalse();
		verify(scriptWriter, times(1)).write(any());
		verify(scriptStore).fail(SCRIPT_ID, ScriptFailReason.AI_ERROR);
	}

	@Test
	void 다시_해도_같은_오류면_재시도하지_않는다() {
		when(scriptWriter.write(any())).thenThrow(new ScriptAiException("인증 오류", false));

		service.generate(SCRIPT_ID);

		verify(scriptWriter, times(1)).write(any());
		verify(scriptStore).fail(SCRIPT_ID, ScriptFailReason.AI_ERROR);
	}

	@Test
	void 만드는_도중에_AI를_끄면_재시도하지_않고_실패로_끝낸다() {
		when(scriptWriter.review(any(), any())).thenThrow(new AiDisabledException());

		service.generate(SCRIPT_ID);

		verify(scriptWriter, times(1)).review(any(), any());
		verify(scriptStore).fail(SCRIPT_ID, ScriptFailReason.AI_ERROR);
		verify(scriptStore, never()).complete(any(), any());
	}

	@Test
	void 마지막_AI_응답을_기다리는_동안_AI를_끄면_완성하지_않는다() {
		doThrow(new AiDisabledException()).when(aiSwitch).checkEnabled();

		service.generate(SCRIPT_ID);

		verify(scriptStore).fail(SCRIPT_ID, ScriptFailReason.AI_ERROR);
		verify(scriptStore, never()).complete(any(), any());
	}

	@Test
	void 완성된_대본이_안전하지_않으면_저장하지_않는다() {
		when(safetyChecker.isSafeScript(CONTENT)).thenReturn(false);

		service.generate(SCRIPT_ID);

		verify(scriptStore).fail(SCRIPT_ID, ScriptFailReason.UNSAFE_CONTENT);
		verify(scriptStore, never()).complete(any(), any());
	}

	@Test
	void 저장하다_실패해도_만드는_중으로_남기지_않는다() {
		doThrow(new IllegalStateException("db")).when(scriptStore).complete(any(), any());

		service.generate(SCRIPT_ID);

		verify(scriptStore).fail(SCRIPT_ID, ScriptFailReason.AI_ERROR);
	}
}
