package org.sopt.aepisode.script.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.sopt.aepisode.child.service.ChildService;
import org.sopt.aepisode.consent.service.ConsentService;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.script.ScriptFixtures;
import org.sopt.aepisode.script.domain.Script;
import org.sopt.aepisode.script.domain.ScriptContent;
import org.sopt.aepisode.script.domain.ScriptStatus;
import org.sopt.aepisode.script.exception.ScriptAiException;
import org.sopt.aepisode.script.exception.ScriptErrorCode;
import org.sopt.aepisode.script.repository.ScriptRepository;
import org.sopt.aepisode.script.service.ContentSafetyChecker;
import org.sopt.aepisode.script.service.ScriptGenerationRequester;
import org.sopt.aepisode.script.service.ScriptGenerationService;
import org.sopt.aepisode.script.service.ScriptService;
import org.sopt.aepisode.script.service.ScriptStore;
import org.sopt.aepisode.script.service.ScriptWriter;
import org.sopt.aepisode.star.service.StarService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.auditing.AuditingHandler;
import org.springframework.data.auditing.CurrentDateTimeProvider;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

// 요청 스레드와 대본을 만드는 스레드가 따로 커밋하므로 테스트 트랜잭션을 쓰지 않고 직접 지운다.
@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ScriptApiIntegrationTest {

	private static final String PATH = "/api/v1/scripts";
	private static final String WORRY = "양치를 너무 싫어해요";
	private static final int DAILY_LIMIT = 5;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private ScriptGenerationService scriptGenerationService;

	@Autowired
	private ScriptService scriptService;

	@Autowired
	private ScriptStore scriptStore;

	@Autowired
	private ScriptRepository scriptRepository;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private AuditingHandler auditingHandler;

	@MockitoBean
	private ScriptWriter scriptWriter;

	@MockitoBean
	private ContentSafetyChecker safetyChecker;

	@MockitoSpyBean
	private ScriptGenerationRequester requester;

	@MockitoSpyBean
	private ChildService childService;

	@MockitoSpyBean
	private ConsentService consentService;

	@MockitoSpyBean
	private StarService starService;

	private final List<Long> guardianIds = new ArrayList<>();
	private Long guardianId;

	@BeforeEach
	void setUp() {
		guardianId = saveGuardian();
		saveChild(guardianId);
		saveConsent(guardianId, "AGREED");
		saveStar(guardianId, 1);
		when(safetyChecker.isSafeWorry(anyString())).thenReturn(true);
		when(safetyChecker.isSafeScript(any())).thenReturn(true);
		when(scriptWriter.write(any())).thenReturn("초안");
		when(scriptWriter.review(any(), any())).thenReturn(ScriptFixtures.content());
	}

	@AfterEach
	void tearDown() {
		for (Long id : guardianIds) {
			for (String table : List.of("script", "script_daily_usage", "star_entry", "consent_event", "child")) {
				jdbcTemplate.update("DELETE FROM " + table + " WHERE guardian_id = ?", id);
			}
			jdbcTemplate.update("DELETE FROM guardian WHERE id = ?", id);
		}
		jdbcTemplate.update("UPDATE app_setting SET enabled = true WHERE setting_key = 'AI_GENERATION_ENABLED'");
	}

	@Test
	void 요청하면_202로_접수하고_완성된_대본을_조회할_수_있다() throws Exception {
		create(UUID.randomUUID(), WORRY)
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.status").value("GENERATING"))
				.andExpect(jsonPath("$.error").value(nullValue()));
		Long scriptId = onlyScriptId();
		awaitStatus(scriptId, "READY");

		getScript(guardianId, scriptId)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.scriptId").value(scriptId))
				.andExpect(jsonPath("$.data.status").value("READY"))
				.andExpect(jsonPath("$.data.worry").value(WORRY))
				.andExpect(jsonPath("$.data.title").value("솔이와 톡 쏘는 치약"))
				.andExpect(jsonPath("$.data.scenes.length()").value(5))
				.andExpect(jsonPath("$.data.scenes[0].sceneId").value("c1"))
				.andExpect(jsonPath("$.data.scenes[0].lines[0].lineId").value("c1-1"))
				.andExpect(jsonPath("$.data.scenes[0].lines[0].speaker").value("내레이터"))
				.andExpect(jsonPath("$.data.scenes[0].lines[1].speaker").value("솔이"))
				.andExpect(jsonPath("$.data.choices[0].choiceId").value("A"))
				.andExpect(jsonPath("$.data.choices[0].desirable").value(true))
				.andExpect(jsonPath("$.data.choices[1].choiceId").value("B"))
				.andExpect(jsonPath("$.data.choices[1].scenes[1].lines[0].lineId").value("b2-1"))
				.andExpect(jsonPath("$.data.edited").value(false))
				.andExpect(jsonPath("$.data.regenerable").value(true))
				.andExpect(jsonPath("$.data.failReason").value(nullValue()));
		assertThat(usedCount()).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT content #>> '{choice,options,1,parentGuide,question}' FROM script WHERE id = ?",
				String.class, scriptId)).isEqualTo("그냥 자요 질문");
	}

	@Test
	void 만드는_중이면_빈_내용을_주고_새_요청은_409로_거부한다() throws Exception {
		holdGeneration();
		create(UUID.randomUUID(), WORRY).andExpect(status().isAccepted());

		getScript(guardianId, onlyScriptId())
				.andExpect(jsonPath("$.data.status").value("GENERATING"))
				.andExpect(jsonPath("$.data.title").value(nullValue()))
				.andExpect(jsonPath("$.data.scenes").value(nullValue()))
				.andExpect(jsonPath("$.data.choices").value(nullValue()))
				.andExpect(jsonPath("$.data.regenerable").value(false));
		expectError(create(UUID.randomUUID(), WORRY), 409, "SCRIPT_409_001");
	}

	@Test
	void 같은_키로_다시_요청하면_AI가_꺼져도_처음_대본_ID를_준다() throws Exception {
		holdGeneration();
		UUID key = UUID.randomUUID();
		create(key, WORRY).andExpect(status().isAccepted());
		disableAi();

		create(key, WORRY).andExpect(status().isAccepted())
				.andExpect(jsonPath("$.data.scriptId").value(onlyScriptId()));

		verify(safetyChecker, times(1)).isSafeWorry(anyString());
		verify(requester, times(1)).request(any());
	}

	@ParameterizedTest
	@ValueSource(booleans = {true, false})
	void 동시에_요청해도_대본은_하나만_만든다(boolean sameKey) throws Exception {
		holdGeneration();
		CyclicBarrier bothChecked = new CyclicBarrier(2);
		when(safetyChecker.isSafeWorry(anyString())).thenAnswer(invocation -> {
			bothChecked.await();
			return true;
		});
		UUID key = UUID.randomUUID();

		List<Integer> statuses = new ArrayList<>();
		try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
			Future<Integer> first = executor.submit(() -> statusOf(create(key, WORRY)));
			Future<Integer> second = executor.submit(() -> statusOf(create(sameKey ? key : UUID.randomUUID(), WORRY)));
			statuses.add(first.get());
			statuses.add(second.get());
		}

		assertThat(statuses).containsExactlyInAnyOrder(202, sameKey ? 202 : 409);
		onlyScriptId();
		verify(requester, times(1)).request(any());
	}

	@Test
	void 같은_작업이_동시에_두_번_와도_AI와_횟수는_한_번만_쓴다() throws Exception {
		holdGeneration();
		create(UUID.randomUUID(), WORRY).andExpect(status().isAccepted());
		Long scriptId = onlyScriptId();

		CountDownLatch writing = new CountDownLatch(1);
		CountDownLatch secondDone = new CountDownLatch(1);
		when(scriptWriter.write(any())).thenAnswer(invocation -> {
			writing.countDown();
			// 두 번째 작업이 잘못 시작해 여기로 오면 기다리다 끝나고, 아래 호출 횟수 확인에서 실패한다.
			secondDone.await(5, TimeUnit.SECONDS);
			return "초안";
		});

		try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
			Future<?> first = executor.submit(() -> scriptGenerationService.generate(scriptId));
			assertThat(writing.await(5, TimeUnit.SECONDS)).isTrue();
			scriptGenerationService.generate(scriptId);
			assertThat(scriptStatus(scriptId)).isEqualTo("GENERATING");
			secondDone.countDown();
			first.get();
		}
		scriptGenerationService.generate(scriptId);

		verify(scriptWriter, times(1)).write(any());
		assertThat(scriptStatus(scriptId)).isEqualTo("READY");
		assertThat(usedCount()).isEqualTo(1);
	}

	@Test
	void 새_대본이_완성되면_이전_대본을_지운다() throws Exception {
		Long oldId = saveReadyScript();

		create(UUID.randomUUID(), WORRY).andExpect(status().isAccepted());

		await().atMost(Duration.ofSeconds(5)).until(() -> scriptIds().size() == 1);
		assertThat(scriptIds()).doesNotContain(oldId);
		getScript(guardianId, oldId).andExpect(status().isNotFound());
	}

	@Test
	void 만들다_실패하면_이전_대본을_두고_횟수를_쓰지_않는다() throws Exception {
		Long oldId = saveReadyScript();
		when(scriptWriter.write(any())).thenThrow(new ScriptAiException("인증 오류", false));

		create(UUID.randomUUID(), WORRY).andExpect(status().isAccepted());

		Long newId = scriptIds().stream().filter(id -> !id.equals(oldId)).findFirst().orElseThrow();
		awaitStatus(newId, "FAILED");
		getScript(guardianId, newId)
				.andExpect(jsonPath("$.data.failReason").value("AI_ERROR"))
				.andExpect(jsonPath("$.data.worry").value(WORRY))
				.andExpect(jsonPath("$.data.scenes").value(nullValue()))
				.andExpect(jsonPath("$.data.regenerable").value(false));
		assertThat(scriptStatus(oldId)).isEqualTo("READY");
		assertThat(usedCount()).isZero();
	}

	@Test
	void 안전하지_않은_대본이면_UNSAFE_CONTENT로_실패한다() throws Exception {
		when(safetyChecker.isSafeScript(any())).thenReturn(false);

		create(UUID.randomUUID(), WORRY).andExpect(status().isAccepted());

		Long scriptId = onlyScriptId();
		awaitStatus(scriptId, "FAILED");
		getScript(guardianId, scriptId).andExpect(jsonPath("$.data.failReason").value("UNSAFE_CONTENT"));
	}

	@Test
	void 작업을_맡기지_못하면_만드는_중으로_남기지_않는다() throws Exception {
		doThrow(new RejectedExecutionException()).when(requester).request(any());

		create(UUID.randomUUID(), WORRY).andExpect(status().isAccepted());

		assertThat(scriptStatus(onlyScriptId())).isEqualTo("FAILED");
	}

	@Test
	void 오래_멈춘_대본은_실패로_바꾸고_새로_만들_수_있다() throws Exception {
		holdGeneration();
		create(UUID.randomUUID(), WORRY).andExpect(status().isAccepted());
		Long stuckId = onlyScriptId();
		jdbcTemplate.update("UPDATE script SET created_at = now() - interval '19 minutes' WHERE id = ?", stuckId);
		getScript(guardianId, stuckId).andExpect(jsonPath("$.data.status").value("GENERATING"));

		jdbcTemplate.update("UPDATE script SET created_at = now() - interval '21 minutes' WHERE id = ?", stuckId);

		create(UUID.randomUUID(), WORRY).andExpect(status().isAccepted());
		assertThat(scriptStatus(stuckId)).isEqualTo("FAILED");
		assertThat(scriptIds()).hasSize(2);
	}

	@Test
	void 오래_멈춘_대본을_조회하면_실패로_보여준다() throws Exception {
		holdGeneration();
		create(UUID.randomUUID(), WORRY).andExpect(status().isAccepted());
		Long stuckId = onlyScriptId();
		jdbcTemplate.update("UPDATE script SET created_at = now() - interval '21 minutes' WHERE id = ?", stuckId);

		getScript(guardianId, stuckId)
				.andExpect(jsonPath("$.data.status").value("FAILED"))
				.andExpect(jsonPath("$.data.failReason").value("AI_ERROR"));

		// 뒤늦게 작업이 와도 이미 끝난 대본은 다시 만들지 않는다.
		scriptGenerationService.generate(stuckId);
		verify(scriptWriter, never()).write(any());
	}

	@Test
	void 오래_기다린_작업은_AI를_부르지_않고_실패로_끝낸다() throws Exception {
		holdGeneration();
		Long previousId = saveReadyScript();
		create(UUID.randomUUID(), WORRY).andExpect(status().isAccepted());
		Long waitingId = scriptIds().stream().filter(id -> !id.equals(previousId)).findFirst().orElseThrow();
		jdbcTemplate.update("UPDATE script SET created_at = now() - interval '21 minutes' WHERE id = ?", waitingId);

		scriptGenerationService.generate(waitingId);

		verify(scriptWriter, never()).write(any());
		assertThat(scriptStatus(waitingId)).isEqualTo("FAILED");
		assertThat(scriptStatus(previousId)).isEqualTo("READY");
		assertThat(usedCount()).isZero();
	}

	@Test
	void 늦게_시작한_대본은_시작한_때부터_10분을_센다() throws Exception {
		holdGeneration();
		create(UUID.randomUUID(), WORRY).andExpect(status().isAccepted());
		Long scriptId = onlyScriptId();
		jdbcTemplate.update("""
				UPDATE script SET created_at = now() - interval '25 minutes', started_at = now() - interval '9 minutes'
				WHERE id = ?
				""", scriptId);
		getScript(guardianId, scriptId).andExpect(jsonPath("$.data.status").value("GENERATING"));

		jdbcTemplate.update("UPDATE script SET started_at = now() - interval '11 minutes' WHERE id = ?", scriptId);
		getScript(guardianId, scriptId).andExpect(jsonPath("$.data.status").value("FAILED"));
	}

	@Test
	void 실패로_바꾸기_직전에_시작한_대본은_계속_만든다() throws Exception {
		holdGeneration();
		create(UUID.randomUUID(), WORRY).andExpect(status().isAccepted());
		Long scriptId = onlyScriptId();
		jdbcTemplate.update("UPDATE script SET created_at = now() - interval '21 minutes' WHERE id = ?", scriptId);

		TransactionTemplate getting = new TransactionTemplate(transactionManager);
		TransactionTemplate starting = new TransactionTemplate(transactionManager);
		starting.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		getting.executeWithoutResult(status -> {
			scriptRepository.findById(scriptId).orElseThrow();
			starting.executeWithoutResult(inner ->
					jdbcTemplate.update("UPDATE script SET started_at = now() WHERE id = ?", scriptId));
			scriptStore.get(guardianId, scriptId);
		});

		assertThat(scriptStatus(scriptId)).isEqualTo("GENERATING");
	}

	@Test
	void 키를_찾은_직후_같은_요청이_저장되면_그_대본_ID를_준다() throws Exception {
		holdGeneration();
		UUID key = UUID.randomUUID();
		TransactionTemplate firstRequest = new TransactionTemplate(transactionManager);
		firstRequest.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		// 아이 정보 조회는 키 조회와 만들 수 있는지 확인하는 단계 사이에 있다.
		doAnswer(invocation -> {
			firstRequest.executeWithoutResult(status -> scriptStore.create(guardianId, key.toString(), WORRY));
			return invocation.callRealMethod();
		}).when(childService).getProfile(guardianId);

		create(key, WORRY).andExpect(status().isAccepted())
				.andExpect(jsonPath("$.data.scriptId").value(onlyScriptId()));
	}

	@ParameterizedTest
	@ValueSource(booleans = {true, false})
	void 고민_확인이_실패해도_그_사이_같은_요청이_저장됐으면_그_대본_ID를_준다(boolean timeout) throws Exception {
		holdGeneration();
		UUID key = UUID.randomUUID();
		when(safetyChecker.isSafeWorry(anyString())).thenAnswer(invocation -> {
			scriptStore.create(guardianId, key.toString(), WORRY);
			if (timeout) {
				throw new ScriptAiException("시간 초과", true);
			}
			return false;
		});

		create(key, WORRY).andExpect(status().isAccepted())
				.andExpect(jsonPath("$.data.scriptId").value(onlyScriptId()));
	}

	@Test
	void 고민을_확인하는_사이_하루_횟수를_다_쓰면_접수하지_않는다() throws Exception {
		LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
		saveUsage(today, DAILY_LIMIT - 1);
		holdGeneration();
		when(safetyChecker.isSafeWorry(anyString())).thenAnswer(invocation -> {
			Long otherId = scriptStore.create(guardianId, UUID.randomUUID().toString(), WORRY).getId();
			scriptStore.complete(otherId, ScriptFixtures.content());
			return true;
		});

		expectError(create(UUID.randomUUID(), WORRY), 429, "SCRIPT_429_002");

		assertThat(scriptStatus(onlyScriptId())).isEqualTo("READY");
		assertThat(usedCount()).isEqualTo(DAILY_LIMIT);
	}

	@Test
	void 고민에_NUL_문자가_있으면_지우고_접수한다() throws Exception {
		holdGeneration();

		create(UUID.randomUUID(), "양치를\\u0000 싫어해요").andExpect(status().isAccepted());

		getScript(guardianId, onlyScriptId()).andExpect(jsonPath("$.data.worry").value("양치를 싫어해요"));
	}

	@Test
	void 만드는_중이_아닌데_저장에_실패하면_만드는_중이라고_답하지_않는다() {
		// 보호자가 없어 외래 키에 걸리는 상황이다.
		Long missingGuardianId = Long.MAX_VALUE;
		doNothing().when(consentService).checkExternalAiConsent(missingGuardianId);
		doNothing().when(starService).checkHasStar(missingGuardianId);
		doReturn(null).when(childService).getProfile(missingGuardianId);

		assertThatThrownBy(() -> scriptService.createScript(missingGuardianId, UUID.randomUUID(), WORRY))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void 대본을_저장하다_실패해도_고민과_대본을_로그에_남기지_않는다(CapturedOutput output) throws Exception {
		ScriptContent content = ScriptFixtures.content();
		when(scriptWriter.review(any(), any())).thenReturn(new ScriptContent("비밀제목\u0000", content.ageGroup(),
				content.characters(), content.places(), content.scenes(), content.choice(), content.promise()));
		create(UUID.randomUUID(), "비밀고민입니다").andExpect(status().isAccepted());
		awaitStatus(onlyScriptId(), "FAILED");

		holdGeneration();
		when(scriptWriter.review(any(), any())).thenReturn(content);
		jdbcTemplate.update("DELETE FROM script WHERE guardian_id = ?", guardianId);
		create(UUID.randomUUID(), "비밀고민입니다").andExpect(status().isAccepted());
		Long scriptId = onlyScriptId();
		// 완성 시각이 접수 시각보다 빠르면 DB 검사 조건에 걸린다.
		jdbcTemplate.update("UPDATE script SET created_at = now() + interval '1 minute' WHERE id = ?", scriptId);
		scriptGenerationService.generate(scriptId);

		assertThat(scriptStatus(scriptId)).isEqualTo("FAILED");
		assertThat(output).contains("ck_script_completed_at")
				.doesNotContain("비밀고민").doesNotContain("비밀제목").doesNotContain("치카치카");
	}

	@Test
	void 실패로_바꾸기_직전에_완성되면_완성된_대본을_그대로_둔다() throws Exception {
		holdGeneration();
		create(UUID.randomUUID(), WORRY).andExpect(status().isAccepted());
		Long scriptId = onlyScriptId();
		jdbcTemplate.update("UPDATE script SET created_at = now() - interval '21 minutes' WHERE id = ?", scriptId);

		TransactionTemplate getting = new TransactionTemplate(transactionManager);
		TransactionTemplate completing = new TransactionTemplate(transactionManager);
		completing.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		getting.executeWithoutResult(status -> {
			// 조회가 만드는 중인 대본을 읽은 뒤, 잠그기 전에 다른 스레드가 완성한 상황이다.
			scriptRepository.findById(scriptId).orElseThrow();
			completing.executeWithoutResult(inner -> scriptStore.complete(scriptId, ScriptFixtures.content()));
			assertThat(scriptStore.get(guardianId, scriptId).getStatus()).isEqualTo(ScriptStatus.READY);
		});

		assertThat(scriptStatus(scriptId)).isEqualTo("READY");
	}

	@Test
	void 남의_대본과_없는_대본은_똑같이_404로_답한다() throws Exception {
		Long scriptId = saveReadyScript();
		Long otherGuardianId = saveGuardian();

		expectError(getScript(otherGuardianId, scriptId), 404, "SCRIPT_404_001");
		expectError(getScript(guardianId, Long.MAX_VALUE), 404, "SCRIPT_404_001");
	}

	@Test
	void 보관_기간이_지난_대본은_404로_답한다() throws Exception {
		Long scriptId = saveReadyScript();
		// DB가 만료일을 완성일에서 7일 뒤로 강제하므로 세 시각을 함께 옮긴다.
		String moveBack = """
				UPDATE script SET created_at = created_at - ?::interval, completed_at = completed_at - ?::interval,
					expires_at = expires_at - ?::interval WHERE id = ?
				""";
		jdbcTemplate.update(moveBack, "167 hours", "167 hours", "167 hours", scriptId);
		getScript(guardianId, scriptId).andExpect(status().isOk());

		jdbcTemplate.update(moveBack, "1 hour", "1 hour", "1 hour", scriptId);
		expectError(getScript(guardianId, scriptId), 404, "SCRIPT_404_001");
	}

	@Test
	void 로그인하지_않으면_401로_거부한다() throws Exception {
		mockMvc.perform(get(PATH + "/1")).andExpect(status().isUnauthorized());
		mockMvc.perform(post(PATH).header("Idempotency-Key", UUID.randomUUID())
				.contentType(MediaType.APPLICATION_JSON).content(body(WORRY))).andExpect(status().isUnauthorized());
	}

	@Test
	void 키나_고민이_없거나_형식이_틀리면_공통_400으로_거부한다() throws Exception {
		expectErrorCode(mockMvc.perform(post(PATH).with(login(guardianId))
				.contentType(MediaType.APPLICATION_JSON).content(body(WORRY))), 400, "COMMON_400_002");
		expectErrorCode(mockMvc.perform(post(PATH).with(login(guardianId)).header("Idempotency-Key", "not-uuid")
				.contentType(MediaType.APPLICATION_JSON).content(body(WORRY))), 400, "COMMON_400_002");
		expectErrorCode(mockMvc.perform(post(PATH).with(login(guardianId))
				.header("Idempotency-Key", UUID.randomUUID())
				.contentType(MediaType.APPLICATION_JSON).content("{}")), 400, "COMMON_400_002");
		expectErrorCode(mockMvc.perform(get(PATH + "/abc").with(login(guardianId))), 400, "COMMON_400_002");
	}

	@Test
	void 글자_수와_전화번호가_틀리면_400으로_거부한다() throws Exception {
		expectRejected(create(UUID.randomUUID(), "싫어요"), 400, "SCRIPT_400_001");
		expectRejected(create(UUID.randomUUID(), "010-1234-5678로 연락 주세요"), 400, "SCRIPT_400_002");
	}

	@Test
	void AI를_꺼_두면_접수하지_않고_503으로_답한다() throws Exception {
		Long oldId = saveReadyScript();
		disableAi();

		expectError(create(UUID.randomUUID(), WORRY), 503, "AI_503_001");

		assertThat(scriptIds()).containsExactly(oldId);
		assertThat(usedCount()).isZero();
		verify(safetyChecker, never()).isSafeWorry(anyString());
	}

	@Test
	void 외부_AI_동의를_거둔_상태면_403으로_거부한다() throws Exception {
		saveConsent(guardianId, "DECLINED");

		expectRejected(create(UUID.randomUUID(), WORRY), 403, "CONSENT_403_001");
	}

	@Test
	void 별이_없으면_409로_거부한다() throws Exception {
		saveStar(guardianId, -1);

		expectRejected(create(UUID.randomUUID(), WORRY), 409, "STAR_409_001");
	}

	@Test
	void 아이를_등록하지_않았으면_404로_거부한다() throws Exception {
		jdbcTemplate.update("DELETE FROM child WHERE guardian_id = ?", guardianId);

		expectRejected(create(UUID.randomUUID(), WORRY), 404, "CHILD_404_001");
	}

	@Test
	void 하루_횟수를_다_쓰면_429로_거부하고_어제_횟수는_세지_않는다() throws Exception {
		holdGeneration();
		LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
		saveUsage(today.minusDays(1), DAILY_LIMIT);
		saveUsage(today, DAILY_LIMIT);
		expectRejected(create(UUID.randomUUID(), WORRY), 429, "SCRIPT_429_002");

		jdbcTemplate.update("UPDATE script_daily_usage SET generation_count = ? WHERE guardian_id = ? AND usage_date = ?",
				DAILY_LIMIT - 1, guardianId, today);
		create(UUID.randomUUID(), WORRY).andExpect(status().isAccepted());
	}

	@Test
	void 저장_직후_자정이_지나도_접수한_날의_횟수를_확인하고_차감한다() {
		LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
		saveUsage(today.minusDays(1), DAILY_LIMIT);
		// 저장할 때는 어제였고, 횟수를 확인할 때는 오늘이 된 상황을 만든다.
		auditingHandler.setDateTimeProvider(() -> Optional.of(LocalDateTime.now().minusDays(1)));
		try {
			assertThatThrownBy(() -> scriptStore.create(guardianId, UUID.randomUUID().toString(), WORRY))
					.isInstanceOfSatisfying(BusinessException.class, exception ->
							assertThat(exception.getErrorCode()).isEqualTo(ScriptErrorCode.DAILY_LIMIT_EXCEEDED));
			assertThat(scriptIds()).isEmpty();

			jdbcTemplate.update("UPDATE script_daily_usage SET generation_count = ? WHERE guardian_id = ?",
					DAILY_LIMIT - 1, guardianId);
			Script script = scriptStore.create(guardianId, UUID.randomUUID().toString(), WORRY);
			scriptStore.complete(script.getId(), ScriptFixtures.content());
		} finally {
			auditingHandler.setDateTimeProvider(CurrentDateTimeProvider.INSTANCE);
		}

		assertThat(jdbcTemplate.queryForList(
				"SELECT usage_date || ':' || generation_count FROM script_daily_usage WHERE guardian_id = ?",
				String.class, guardianId)).containsExactly(today.minusDays(1) + ":" + DAILY_LIMIT);
	}

	@Test
	void 알맞지_않은_고민은_422로_거부하고_1분에_5번을_넘으면_429로_거부한다() throws Exception {
		when(safetyChecker.isSafeWorry(anyString())).thenReturn(false);
		for (int count = 0; count < 5; count++) {
			expectError(create(UUID.randomUUID(), WORRY), 422, "SCRIPT_422_001");
		}

		expectError(create(UUID.randomUUID(), WORRY), 429, "SCRIPT_429_001");

		assertThat(scriptIds()).isEmpty();
		assertThat(usedCount()).isZero();
		verify(safetyChecker, times(5)).isSafeWorry(anyString());
	}

	@Test
	void 고민을_확인하는_AI가_실패하면_503으로_답한다() throws Exception {
		when(safetyChecker.isSafeWorry(anyString())).thenThrow(new ScriptAiException("시간 초과", true));

		expectError(create(UUID.randomUUID(), WORRY), 503, "SCRIPT_503_001");
		assertThat(scriptIds()).isEmpty();
	}

	private void expectRejected(ResultActions result, int status, String code) throws Exception {
		expectError(result, status, code);
		assertThat(scriptIds()).isEmpty();
		verify(safetyChecker, never()).isSafeWorry(anyString());
	}

	private void expectError(ResultActions result, int status, String code) throws Exception {
		expectErrorCode(result, status, code).andExpect(jsonPath("$.error.errorMessage").value(nullValue()));
	}

	private ResultActions expectErrorCode(ResultActions result, int status, String code) throws Exception {
		return result.andExpect(status().is(status))
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(jsonPath("$.error.code").value(code))
				.andExpect(jsonPath("$.error.message").isNotEmpty());
	}

	private ResultActions create(UUID key, String worry) throws Exception {
		return mockMvc.perform(post(PATH).with(login(guardianId)).header("Idempotency-Key", key)
				.contentType(MediaType.APPLICATION_JSON).content(body(worry)));
	}

	private ResultActions getScript(Long guardian, Long scriptId) throws Exception {
		return mockMvc.perform(get(PATH + "/" + scriptId).with(login(guardian)));
	}

	private RequestPostProcessor login(Long guardian) {
		return jwt().jwt(token -> token.subject(guardian.toString()));
	}

	private String body(String worry) {
		return "{\"worry\":\"" + worry + "\"}";
	}

	private int statusOf(ResultActions result) {
		return result.andReturn().getResponse().getStatus();
	}

	// 만드는 중인 상태를 확인할 수 있게 뒤에서 실행하지 않는다.
	private void holdGeneration() {
		doAnswer(invocation -> null).when(requester).request(any());
	}

	private void disableAi() {
		jdbcTemplate.update("UPDATE app_setting SET enabled = false WHERE setting_key = 'AI_GENERATION_ENABLED'");
	}

	private void awaitStatus(Long scriptId, String status) {
		await().atMost(Duration.ofSeconds(5)).until(() -> status.equals(scriptStatus(scriptId)));
	}

	private String scriptStatus(Long scriptId) {
		return jdbcTemplate.queryForObject("SELECT status FROM script WHERE id = ?", String.class, scriptId);
	}

	private Long onlyScriptId() {
		assertThat(scriptIds()).hasSize(1);
		return scriptIds().getFirst();
	}

	private List<Long> scriptIds() {
		return jdbcTemplate.queryForList("SELECT id FROM script WHERE guardian_id = ?", Long.class, guardianId);
	}

	private int usedCount() {
		return jdbcTemplate.queryForObject(
				"SELECT COALESCE(SUM(generation_count), 0) FROM script_daily_usage WHERE guardian_id = ?",
				Integer.class, guardianId);
	}

	private Long saveGuardian() {
		Long id = jdbcTemplate.queryForObject("""
				INSERT INTO guardian (provider, subject, status, created_at, updated_at)
				VALUES ('GOOGLE', ?, 'ACTIVE', now(), now()) RETURNING id
				""", Long.class, UUID.randomUUID().toString());
		guardianIds.add(id);
		return id;
	}

	private void saveChild(Long guardian) {
		jdbcTemplate.update("""
				INSERT INTO child (guardian_id, nickname, birth_year, birth_month, gender, created_at, updated_at)
				VALUES (?, '솔이', 2022, 5, 'FEMALE', now(), now())
				""", guardian);
	}

	private void saveConsent(Long guardian, String decision) {
		jdbcTemplate.update("""
				INSERT INTO consent_event (guardian_id, purpose, policy_version, decision, created_at)
				VALUES (?, 'EXTERNAL_AI', 'v1', ?, now())
				""", guardian, decision);
	}

	private void saveStar(Long guardian, int delta) {
		jdbcTemplate.update("""
				INSERT INTO star_entry (guardian_id, entry_type, delta, business_date, event_key, created_at)
				VALUES (?, 'TEST', ?, current_date, ?, now())
				""", guardian, delta, UUID.randomUUID().toString());
	}

	private void saveUsage(LocalDate date, int count) {
		jdbcTemplate.update("""
				INSERT INTO script_daily_usage (guardian_id, usage_date, generation_count, created_at, updated_at)
				VALUES (?, ?, ?, now(), now())
				""", guardianId, date, count);
	}

	private Long saveReadyScript() {
		return jdbcTemplate.queryForObject("""
				INSERT INTO script (guardian_id, request_key, concern, title, status, is_edited, rewrite_used,
					completed_at, expires_at, created_at, updated_at)
				VALUES (?, ?, '이전 고민이에요', '이전 대본', 'READY', false, false,
					now(), now() + interval '168 hours', now(), now()) RETURNING id
				""", Long.class, guardianId, UUID.randomUUID().toString());
	}
}
