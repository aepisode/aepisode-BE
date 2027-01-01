package org.sopt.aepisode.story.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.script.ScriptFixtures;
import org.sopt.aepisode.script.service.ScriptStore;
import org.sopt.aepisode.star.service.StarService;
import org.sopt.aepisode.story.domain.ProductionFailureCode;
import org.sopt.aepisode.story.service.StoryProductionRequester;
import org.sopt.aepisode.story.service.StoryProductionService;
import org.sopt.aepisode.story.service.StoryProductionStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

// 동시 요청이 따로 커밋하므로 테스트 트랜잭션을 쓰지 않고 직접 지운다.
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CreateStoryIntegrationTest {

    private static final String PATH = "/api/v1/stories";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private StoryProductionService storyProductionService;

    @Autowired
    private StoryProductionStore storyProductionStore;

    @Autowired
    private ScriptStore scriptStore;

    @MockitoSpyBean
    private StarService starService;

    @MockitoSpyBean
    private StoryProductionRequester requester;

    @MockitoBean
    private Clock clock;

    private final List<Long> guardianIds = new ArrayList<>();
    private Long guardianId;
    private Long scriptId;

    @BeforeEach
    void setUp() {
        when(clock.getZone()).thenReturn(ZoneId.of("Asia/Seoul"));
        setTime("2027-01-01T10:00:00+09:00");
        doNothing().when(requester).request(anyLong());
        guardianId = saveGuardian();
        saveConsent(guardianId, "AGREED");
        scriptId = saveScript(guardianId, "READY");
    }

    @AfterEach
    void tearDown() {
        for (Long id : guardianIds) {
            jdbcTemplate.update("DELETE FROM star_entry WHERE guardian_id = ?", id);
            jdbcTemplate.update("""
                    DELETE FROM scene_sentence WHERE scene_id IN (
                        SELECT c.id FROM scene c JOIN story s ON s.id = c.story_id WHERE s.owner_id = ?)
                    """, id);
            for (String table : List.of("scene", "story_option", "production")) {
                jdbcTemplate.update(
                        "DELETE FROM " + table + " WHERE story_id IN (SELECT id FROM story WHERE owner_id = ?)", id);
            }
            jdbcTemplate.update("DELETE FROM story WHERE owner_id = ?", id);
            for (String table : List.of("script", "script_daily_usage", "consent_event")) {
                jdbcTemplate.update("DELETE FROM " + table + " WHERE guardian_id = ?", id);
            }
            jdbcTemplate.update("DELETE FROM guardian WHERE id = ?", id);
        }
        jdbcTemplate.update("UPDATE app_setting SET enabled = true WHERE setting_key = 'AI_GENERATION_ENABLED'");
    }

    @Test
    void 요청하면_별_1개를_쓰고_202로_접수한다() throws Exception {
        create(UUID.randomUUID(), scriptId)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.storyId").value(onlyStoryId()))
                .andExpect(jsonPath("$.data.status").value("PROCESSING"))
                .andExpect(jsonPath("$.data.starBalance").value(0))
                .andExpect(jsonPath("$.error").value(nullValue()));

        assertThat(storyStatuses()).containsExactly("PROCESSING");
        assertThat(starTypes()).containsExactly("GRANT", "USE");
        assertThat(count("star_entry WHERE entry_type = 'USE' AND production_id = " + onlyProductionId())).isEqualTo(1);
        verify(requester).request(onlyProductionId());
    }

    @Test
    void 대본을_선택지와_장면과_문장으로_나눠_저장한다() throws Exception {
        create(UUID.randomUUID(), scriptId);

        Long storyId = onlyStoryId();
        assertThat(jdbcTemplate.queryForList("""
                SELECT c.sequence_no || ':' || coalesce(o.option_no::text, '-') || ':' || c.narration
                FROM scene c LEFT JOIN story_option o ON o.id = c.option_id
                WHERE c.story_id = ? ORDER BY c.sequence_no
                """, String.class, storyId)).containsExactly(
                "1:-:c1 장면이에요. 치카치카!", "2:-:c2 장면이에요. 치카치카!", "3:-:c3 장면이에요. 치카치카!",
                "4:-:c4 장면이에요. 치카치카!", "5:-:c5 장면이에요. 치카치카!", "6:1:a1 장면이에요. 치카치카!",
                "7:1:a2 장면이에요. 치카치카!", "8:2:b1 장면이에요. 치카치카!", "9:2:b2 장면이에요. 치카치카!");
        assertThat(jdbcTemplate.queryForList("""
                SELECT option_no || action_text || is_desirable || guide_question || guide_activity
                FROM story_option WHERE story_id = ? ORDER BY option_no
                """, String.class, storyId)).containsExactly(
                "1이를 닦아요true이를 닦아요 질문이를 닦아요 놀이", "2그냥 자요false그냥 자요 질문그냥 자요 놀이");
        assertThat(jdbcTemplate.queryForList("""
                SELECT t.sentence_no || ':' || t.speaker || ':' || t.subtitle FROM scene_sentence t
                JOIN scene c ON c.id = t.scene_id WHERE c.story_id = ? AND c.sequence_no = 9 ORDER BY t.sentence_no
                """, String.class, storyId)).containsExactly("1:narrator:b2 장면이에요.", "2:sol:치카치카!");
    }

    @Test
    void 제작을_맡길_때는_접수가_이미_커밋돼_있다() throws Exception {
        List<String> seen = new ArrayList<>();
        doAnswer(call -> {
            try (ExecutorService other = Executors.newSingleThreadExecutor()) {
                seen.add(other.submit(() -> jdbcTemplate.queryForObject(
                        "SELECT status FROM production WHERE id = ?", String.class, call.<Long>getArgument(0)))
                        .get(10, TimeUnit.SECONDS));
            }
            return null;
        }).when(requester).request(anyLong());

        create(UUID.randomUUID(), scriptId).andExpect(status().isAccepted());

        assertThat(seen).containsExactly("PROCESSING");
    }

    @Test
    void 같은_요청이_다시_오면_AI가_꺼져_있어도_처음_동화를_돌려준다() throws Exception {
        UUID key = UUID.randomUUID();
        create(key, scriptId);
        turnOffAi();

        create(key, scriptId)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.storyId").value(onlyStoryId()))
                .andExpect(jsonPath("$.data.starBalance").value(0));

        assertThat(starTypes()).containsExactly("GRANT", "USE");
        verify(requester, times(1)).request(anyLong());
    }

    @Test
    void 대본이_지워진_뒤에_같은_요청이_와도_처음_동화를_돌려준다() throws Exception {
        UUID key = UUID.randomUUID();
        create(key, scriptId);
        jdbcTemplate.update("DELETE FROM script WHERE id = ?", scriptId);

        create(key, scriptId).andExpect(status().isAccepted()).andExpect(jsonPath("$.data.storyId").value(onlyStoryId()));
    }

    @Test
    void 같은_키로_다른_대본을_보내면_400이다() throws Exception {
        UUID key = UUID.randomUUID();
        create(key, scriptId);

        expectError(create(key, saveScript(guardianId, "READY")), 400, "COMMON_400_002", "입력값이 올바르지 않습니다.");
        assertThat(starTypes()).containsExactly("GRANT", "USE");
    }

    @Test
    void 다른_보호자가_같은_키를_써도_각자_접수한다() throws Exception {
        Long other = saveGuardian();
        saveConsent(other, "AGREED");
        UUID key = UUID.randomUUID();
        create(key, scriptId).andExpect(status().isAccepted());

        create(other, key, saveScript(other, "READY")).andExpect(status().isAccepted());

        assertThat(count("story WHERE owner_id = " + other)).isEqualTo(1);
    }

    @Test
    void 외부_AI_동의가_없으면_403이다() throws Exception {
        saveConsent(guardianId, "DECLINED");

        expectError(create(UUID.randomUUID(), scriptId), 403, "CONSENT_403_001", "외부 AI 서비스 정보 전송 동의가 필요합니다.");
        assertNothingAccepted();
    }

    @Test
    void 없는_대본이나_다른_보호자의_대본이나_기간이_지난_대본이면_404다() throws Exception {
        Long expired = saveScript(guardianId, "READY");
        jdbcTemplate.update("""
                UPDATE script SET created_at = now() - interval '9 days', completed_at = now() - interval '8 days',
                    expires_at = now() - interval '8 days' + interval '168 hours' WHERE id = ?
                """, expired);

        for (Long id : List.of(Long.MAX_VALUE, saveScript(saveGuardian(), "READY"), expired)) {
            expectError(create(UUID.randomUUID(), id), 404, "SCRIPT_404_001", "대본을 찾을 수 없습니다.");
        }
        assertNothingAccepted();
    }

    @Test
    void 별이_없으면_409이고_동화도_남지_않는다() throws Exception {
        starService.getStars(guardianId);
        useStar();

        expectError(create(UUID.randomUUID(), scriptId), 409, "STAR_409_001", "사용할 수 있는 별이 없습니다.");
        assertNothingAccepted();
    }

    @Test
    void 만드는_중인_동화가_있으면_별이_있어도_409다() throws Exception {
        create(UUID.randomUUID(), scriptId);
        setTime("2027-01-02T10:00:00+09:00");

        expectError(create(UUID.randomUUID(), saveScript(guardianId, "READY")),
                409, "STORY_409_001", "이미 만들고 있는 동화가 있습니다.");
        assertThat(starService.getStars(guardianId).balance()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GENERATING", "FAILED"})
    void 완성되지_않은_대본이면_409다(String status) throws Exception {
        expectError(create(UUID.randomUUID(), saveScript(guardianId, status)),
                409, "STORY_409_002", "대본이 아직 준비되지 않았습니다.");
        assertNothingAccepted();
    }

    @Test
    void 이미_동화를_완성한_대본이면_별을_쓰지_않고_409다() throws Exception {
        create(UUID.randomUUID(), scriptId);
        jdbcTemplate.update("UPDATE story SET status = 'COMPLETED' WHERE owner_id = ?", guardianId);
        setTime("2027-01-02T10:00:00+09:00");

        expectError(create(UUID.randomUUID(), scriptId), 409, "STORY_409_005", "이미 동화로 만든 대본입니다.");
        assertThat(starService.getStars(guardianId).balance()).isEqualTo(1);
    }

    @Test
    void AI를_꺼_두면_503이다() throws Exception {
        turnOffAi();

        expectError(create(UUID.randomUUID(), scriptId),
                503, "AI_503_001", "지금은 동화를 만들 수 없습니다. 잠시 후 다시 시도해 주세요.");
        assertNothingAccepted();
    }

    @Test
    void 요청_키나_대본_ID가_없거나_틀리면_400이다() throws Exception {
        mockMvc.perform(post(PATH).with(login(guardianId)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"scriptId\":1}")).andExpect(status().isBadRequest());
        mockMvc.perform(post(PATH).with(login(guardianId)).header("Idempotency-Key", "abc")
                .contentType(MediaType.APPLICATION_JSON).content("{\"scriptId\":1}")).andExpect(status().isBadRequest());
        create(UUID.randomUUID(), null).andExpect(status().isBadRequest());
    }

    @Test
    void 로그인하지_않으면_401이다() throws Exception {
        mockMvc.perform(post(PATH).header("Idempotency-Key", UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON).content("{\"scriptId\":1}")).andExpect(status().isUnauthorized());
    }

    @Test
    void 별_차감에_실패하면_동화와_제작과_장면도_취소된다() {
        doThrow(new IllegalStateException("저장 실패")).when(starServiceTarget()).use(any(), any());

        assertThatThrownBy(() -> storyProductionService.createStory(guardianId, UUID.randomUUID(), scriptId))
                .isInstanceOf(IllegalStateException.class);

        assertNothingAccepted();
    }

    @Test
    void 제작을_맡기지_못하면_실패로_바꾸고_별을_돌려준다() throws Exception {
        doThrow(new IllegalStateException("큐 오류")).when(requester).request(anyLong());

        create(UUID.randomUUID(), scriptId).andExpect(status().isAccepted()).andExpect(jsonPath("$.data.starBalance").value(1));

        assertThat(storyStatuses()).containsExactly("FAILED");
        assertThat(jdbcTemplate.queryForMap(
                "SELECT status, failure_code FROM production WHERE id = ? AND finished_at IS NOT NULL", onlyProductionId()))
                .containsEntry("status", "FAILED").containsEntry("failure_code", "REQUEST_FAILED");
        assertThat(starTypes()).containsExactly("GRANT", "USE", "REFUND");
    }

    @Test
    void SQS를_붙이기_전에는_쓴_별을_돌려주고_실패로_끝난다() throws Exception {
        doCallRealMethod().when(requester).request(anyLong());

        create(UUID.randomUUID(), scriptId).andExpect(jsonPath("$.data.starBalance").value(1));

        assertThat(storyStatuses()).containsExactly("FAILED");
    }

    @Test
    void 실패한_대본으로_다시_요청하면_같은_동화에_새_제작을_만든다() throws Exception {
        doThrow(new IllegalStateException("큐 오류")).doNothing().when(requester).request(anyLong());
        create(UUID.randomUUID(), scriptId);
        Long storyId = onlyStoryId();
        List<Long> sceneIds = sceneIds();

        create(UUID.randomUUID(), scriptId)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.storyId").value(storyId))
                .andExpect(jsonPath("$.data.starBalance").value(0));

        assertThat(storyStatuses()).containsExactly("PROCESSING");
        assertThat(productionStatuses()).containsExactly("FAILED", "PROCESSING");
        assertThat(sceneIds()).isEqualTo(sceneIds);
        assertThat(starTypes()).containsExactly("GRANT", "USE", "REFUND", "USE");
    }

    @Test
    void 실패하면_제작을_요청한_보호자에게만_별을_돌려준다() throws Exception {
        Long other = saveGuardian();
        saveConsent(other, "AGREED");
        create(UUID.randomUUID(), scriptId);
        create(other, UUID.randomUUID(), saveScript(other, "READY"));

        storyProductionStore.fail(onlyProductionId(), ProductionFailureCode.REQUEST_FAILED);

        assertThat(starService.getStars(guardianId).balance()).isEqualTo(1);
        assertThat(starService.getStars(other).balance()).isZero();
        assertThat(count("story WHERE status = 'PROCESSING' AND owner_id = " + other)).isEqualTo(1);
    }

    @Test
    void 자정이_지나_실패하면_오늘_별에_1개를_더_돌려준다() throws Exception {
        create(UUID.randomUUID(), scriptId);
        setTime("2027-01-02T00:00:00+09:00");

        storyProductionStore.fail(onlyProductionId(), ProductionFailureCode.REQUEST_FAILED);

        assertThat(starService.getStars(guardianId).balance()).isEqualTo(2);
    }

    @Test
    void 같은_요청이_동시에_와도_동화_1편과_별_1개만_쓴다() throws Exception {
        UUID key = UUID.randomUUID();

        List<String> results = runTogether(8, () -> createdStoryId(key, scriptId));

        assertThat(results).containsOnly(onlyStoryId().toString());
        assertThat(starTypes()).containsExactly("GRANT", "USE");
        verify(requester, times(1)).request(anyLong());
    }

    @Test
    void 다른_요청이_동시에_오면_별이_여러_개여도_하나만_접수한다() throws Exception {
        starService.getStars(guardianId);
        saveStar("REFUND", 1);
        Long otherScriptId = saveScript(guardianId, "READY");

        AtomicInteger turn = new AtomicInteger();

        List<String> results = runTogether(8, () -> createdStoryId(
                UUID.randomUUID(), turn.getAndIncrement() % 2 == 0 ? scriptId : otherScriptId));

        assertThat(results).containsOnlyOnce(onlyStoryId().toString());
        assertThat(results.stream().filter("STORY_409_001"::equals)).hasSize(7);
        assertThat(starTypes()).containsExactly("GRANT", "REFUND", "USE");
    }

    @Test
    void 실패_처리가_동시에_여러_번_와도_별은_한_번만_돌려준다() throws Exception {
        create(UUID.randomUUID(), scriptId);
        Long productionId = onlyProductionId();

        runTogether(8, () -> {
            storyProductionStore.fail(productionId, ProductionFailureCode.REQUEST_FAILED);
            return "";
        });

        assertThat(starTypes()).containsExactly("GRANT", "USE", "REFUND");
    }

    @Test
    void 실패_처리와_다시_요청이_겹쳐도_별이_맞는다() throws Exception {
        for (int round = 0; round < 10; round++) {
            create(UUID.randomUUID(), scriptId);
            Long productionId = latestProductionId();
            AtomicBoolean first = new AtomicBoolean(true);

            runTogether(2, () -> {
                if (first.getAndSet(false)) {
                    storyProductionStore.fail(productionId, ProductionFailureCode.REQUEST_FAILED);
                    return "";
                }
                return createdStoryId(UUID.randomUUID(), scriptId);
            });

            boolean producing = storyStatuses().equals(List.of("PROCESSING"));
            assertThat(starService.getStars(guardianId).balance()).isEqualTo(producing ? 0 : 1);
            if (producing) {
                storyProductionStore.fail(latestProductionId(), ProductionFailureCode.REQUEST_FAILED);
            }
        }
    }

    @Test
    void 잠금을_기다리다_자정이_지나면_새_날짜의_별을_쓴다() throws Exception {
        starService.getStars(guardianId);
        useStar();
        setTime("2027-01-01T23:59:59+09:00");

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<String> waiting = new TransactionTemplate(transactionManager).execute(status -> {
                jdbcTemplate.queryForList("SELECT id FROM guardian WHERE id = ? FOR UPDATE", guardianId);
                Future<String> request = executor.submit(() -> createdStoryId(UUID.randomUUID(), scriptId));
                awaitBlocked();
                setTime("2027-01-02T00:00:00+09:00");
                return request;
            });
            assertThat(waiting.get(20, TimeUnit.SECONDS)).isEqualTo(onlyStoryId().toString());
        }

        assertThat(jdbcTemplate.queryForList(
                "SELECT entry_type || ' ' || business_date FROM star_entry WHERE guardian_id = ? ORDER BY id",
                String.class, guardianId))
                .containsExactly("GRANT 2027-01-01", "USE 2027-01-01", "GRANT 2027-01-02", "USE 2027-01-02");
    }

    @Test
    void 접수와_동시에_새_대본이_완성돼_이전_대본이_지워져도_내용이_남는다() throws Exception {
        Long generating = saveScript(guardianId, "GENERATING");
        ExecutorService executor = Executors.newSingleThreadExecutor();
        List<Future<?>> completing = new ArrayList<>();
        doAnswer(call -> {
            Object result = call.callRealMethod();
            // 접수가 대본을 잠근 뒤 커밋하기 전에 새 대본이 완성되는 순서를 만든다.
            completing.add(executor.submit(() -> scriptStore.complete(generating, ScriptFixtures.content())));
            awaitBlocked();
            return result;
        }).when(starServiceTarget()).use(any(), any());

        try {
            create(UUID.randomUUID(), scriptId).andExpect(status().isAccepted());
            completing.getFirst().get(20, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        assertThat(count("script WHERE id = " + scriptId)).isZero();
        Map<String, Object> production = jdbcTemplate.queryForMap("""
                SELECT script_id, script_content #>> '{scenes,0,imagePrompt}' AS prompt,
                    script_content #>> '{characters,0,look}' AS look FROM production WHERE id = ?
                """, onlyProductionId());
        assertThat(production).containsEntry("script_id", scriptId)
                .containsEntry("prompt", "c1 그림 설명").containsEntry("look", "4세 여자아이, 노란 잠옷");
        // 대본 연결이 비워진 뒤에도 실패 처리와 별 반환이 된다.
        storyProductionStore.fail(onlyProductionId(), ProductionFailureCode.REQUEST_FAILED);
        assertThat(storyStatuses()).containsExactly("FAILED");
    }

    @Test
    void 대본이_먼저_지워지면_404이고_별을_쓰지_않는다() throws Exception {
        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<String> waiting = new TransactionTemplate(transactionManager).execute(status -> {
                jdbcTemplate.update("DELETE FROM script WHERE id = ?", scriptId);
                Future<String> request = executor.submit(() -> createdStoryId(UUID.randomUUID(), scriptId));
                awaitBlocked();
                return request;
            });
            assertThat(waiting.get(20, TimeUnit.SECONDS)).isEqualTo("SCRIPT_404_001");
        }
        assertNothingAccepted();
    }

    // 트랜잭션 안에서만 부를 수 있는 메서드라, 트랜잭션 프록시를 거치면 동작을 지정할 수 없다.
    private StarService starServiceTarget() {
        return AopTestUtils.getUltimateTargetObject(starService);
    }

    private ResultActions create(UUID key, Long script) throws Exception {
        return create(guardianId, key, script);
    }

    private ResultActions create(Long guardian, UUID key, Long script) throws Exception {
        return mockMvc.perform(post(PATH).with(login(guardian)).header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content("{\"scriptId\":" + script + "}"));
    }

    private RequestPostProcessor login(Long guardian) {
        return jwt().jwt(token -> token.subject(guardian.toString()));
    }

    // 성공하면 동화 ID를, 거절되면 에러 코드를 준다.
    private String createdStoryId(UUID key, Long script) {
        try {
            return storyProductionService.createStory(guardianId, key, script).storyId().toString();
        } catch (BusinessException exception) {
            return exception.getErrorCode().getCode();
        }
    }

    private List<String> runTogether(int threads, Callable<String> task) throws Exception {
        CyclicBarrier start = new CyclicBarrier(threads);
        List<String> values = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
            List<Future<String>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    return task.call();
                }));
            }
            for (Future<String> future : futures) {
                values.add(future.get(20, TimeUnit.SECONDS));
            }
        }
        return values;
    }

    // 다른 연결이 잠금을 기다리기 시작할 때까지 기다린다.
    private void awaitBlocked() {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (jdbcTemplate.queryForObject("""
                SELECT count(*) FROM pg_stat_activity
                WHERE datname = current_database() AND pg_backend_pid() = ANY(pg_blocking_pids(pid))
                """, Long.class) == 0) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("잠금을 기다리는 요청이 없다.");
            }
            Thread.onSpinWait();
        }
    }

    private void expectError(ResultActions result, int status, String code, String message) throws Exception {
        result.andExpect(status().is(status))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(jsonPath("$.error.code").value(code))
                .andExpect(jsonPath("$.error.message").value(message));
    }

    private void assertNothingAccepted() {
        assertThat(count("story WHERE owner_id = " + guardianId)).isZero();
        assertThat(count("star_entry WHERE production_id IS NOT NULL AND guardian_id = " + guardianId)).isZero();
        verify(requester, never()).request(anyLong());
    }

    private long count(String tableAndCondition) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM " + tableAndCondition, Long.class);
    }

    private Long onlyStoryId() {
        return jdbcTemplate.queryForObject("SELECT id FROM story WHERE owner_id = ?", Long.class, guardianId);
    }

    private Long onlyProductionId() {
        return jdbcTemplate.queryForObject(
                "SELECT p.id FROM production p JOIN story s ON s.id = p.story_id WHERE s.owner_id = ?", Long.class, guardianId);
    }

    private Long latestProductionId() {
        return jdbcTemplate.queryForObject("""
                SELECT max(p.id) FROM production p JOIN story s ON s.id = p.story_id WHERE s.owner_id = ?
                """, Long.class, guardianId);
    }

    private List<String> storyStatuses() {
        return jdbcTemplate.queryForList(
                "SELECT status FROM story WHERE owner_id = ? ORDER BY id", String.class, guardianId);
    }

    private List<String> productionStatuses() {
        return jdbcTemplate.queryForList("""
                SELECT p.status FROM production p JOIN story s ON s.id = p.story_id WHERE s.owner_id = ? ORDER BY p.id
                """, String.class, guardianId);
    }

    private List<Long> sceneIds() {
        return jdbcTemplate.queryForList("""
                SELECT c.id FROM scene c JOIN story s ON s.id = c.story_id WHERE s.owner_id = ? ORDER BY c.id
                """, Long.class, guardianId);
    }

    private List<String> starTypes() {
        return jdbcTemplate.queryForList(
                "SELECT entry_type FROM star_entry WHERE guardian_id = ? ORDER BY id", String.class, guardianId);
    }

    private void setTime(String time) {
        when(clock.instant()).thenReturn(OffsetDateTime.parse(time).toInstant());
    }

    private void turnOffAi() {
        jdbcTemplate.update("UPDATE app_setting SET enabled = false WHERE setting_key = 'AI_GENERATION_ENABLED'");
    }

    private Long saveGuardian() {
        Long id = jdbcTemplate.queryForObject("""
                INSERT INTO guardian (provider, subject, status, created_at, updated_at)
                VALUES ('GOOGLE', ?, 'ACTIVE', now(), now()) RETURNING id
                """, Long.class, UUID.randomUUID().toString());
        guardianIds.add(id);
        return id;
    }

    private void saveConsent(Long guardian, String decision) {
        jdbcTemplate.update("""
                INSERT INTO consent_event (guardian_id, purpose, policy_version, decision, created_at)
                VALUES (?, 'EXTERNAL_AI', 'v1', ?, now())
                """, guardian, decision);
    }

    private void useStar() {
        saveStar("USE", -1);
    }

    private void saveStar(String type, int delta) {
        jdbcTemplate.update("""
                INSERT INTO star_entry (guardian_id, entry_type, delta, business_date, event_key, created_at)
                VALUES (?, ?, ?, '2027-01-01', ?, now())
                """, guardianId, type, delta, UUID.randomUUID().toString());
    }

    private Long saveScript(Long guardian, String status) {
        boolean ready = "READY".equals(status);
        return jdbcTemplate.queryForObject("""
                INSERT INTO script (guardian_id, request_key, concern, title, content, status, is_edited, rewrite_used,
                    completed_at, expires_at, created_at, updated_at)
                VALUES (?, ?, '양치를 너무 싫어해요', ?, ?::jsonb, ?, false, false,
                    CASE WHEN ? THEN now() END, CASE WHEN ? THEN now() + interval '168 hours' END, now(), now())
                RETURNING id
                """, Long.class, guardian, UUID.randomUUID().toString(),
                ready ? ScriptFixtures.content().title() : null,
                ready ? objectMapper.writeValueAsString(ScriptFixtures.content()) : null, status, ready, ready);
    }
}
