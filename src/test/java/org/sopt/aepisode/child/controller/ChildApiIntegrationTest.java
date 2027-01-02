package org.sopt.aepisode.child.controller;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 동시 요청이 따로 커밋하므로 테스트 트랜잭션을 쓰지 않고 직접 지운다.
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ChildApiIntegrationTest {

    private static final String PATH = "/api/v1/children";
    private static final String BODY = """
            {"name":"하준","birthYear":2021,"birthMonth":5,"gender":"MALE"}
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<Long> guardianIds = new ArrayList<>();
    private Long guardianId;

    @BeforeEach
    void setUp() {
        guardianId = saveGuardian("ACTIVE");
    }

    @AfterEach
    void tearDown() {
        for (Long id : guardianIds) {
            jdbcTemplate.update("DELETE FROM child WHERE guardian_id = ?", id);
            jdbcTemplate.update("DELETE FROM guardian_notice WHERE guardian_id = ?", id);
            jdbcTemplate.update("DELETE FROM consent_event WHERE guardian_id = ?", id);
            jdbcTemplate.update("DELETE FROM guardian WHERE id = ?", id);
        }
    }

    @Test
    void 보호자_동의를_마쳤으면_회신이_없어도_아이를_등록하고_가입을_완료한다() throws Exception {
        completeGuardianConsent(guardianId);

        create(guardianId, """
                {"name":" 하준 ","birthYear":2021,"birthMonth":5,"gender":"MALE"}
                """)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.childId").isNumber())
                .andExpect(jsonPath("$.data.name").value("하준"))
                .andExpect(jsonPath("$.data.birthYear").value(2021))
                .andExpect(jsonPath("$.data.birthMonth").value(5))
                .andExpect(jsonPath("$.data.gender").value("MALE"))
                .andExpect(jsonPath("$.data.onboardingStep").value("DONE"))
                .andExpect(jsonPath("$.error").value(nullValue()));

        assertThat(savedChildren(guardianId)).containsExactly("하준 2021 5 MALE");
    }

    @Test
    void 요청에_다른_보호자_ID를_넣어도_로그인한_보호자의_아이로_등록한다() throws Exception {
        completeGuardianConsent(guardianId);
        Long otherGuardianId = saveGuardian("ACTIVE");

        create(guardianId, """
                {"guardianId":%d,"name":"하준","birthYear":2021,"birthMonth":5,"gender":"MALE"}
                """.formatted(otherGuardianId)).andExpect(status().isCreated());

        assertThat(savedChildren(guardianId)).hasSize(1);
        assertThat(savedChildren(otherGuardianId)).isEmpty();
    }

    @Test
    void 이미_아이를_등록했으면_409이고_기존_정보를_바꾸지_않는다() throws Exception {
        completeGuardianConsent(guardianId);
        create(guardianId, BODY).andExpect(status().isCreated());

        expectRejected("""
                {"name":"서연","birthYear":2020,"birthMonth":3,"gender":"FEMALE"}
                """, 409, "CHILD_409_001", "아이는 1명만 등록할 수 있습니다.");

        assertThat(savedChildren(guardianId)).containsExactly("하준 2021 5 MALE");
    }

    @Test
    void 동시에_등록해도_한_명만_저장하고_나머지는_409다() throws Exception {
        completeGuardianConsent(guardianId);
        int requests = 5;
        CyclicBarrier start = new CyclicBarrier(requests);
        List<Integer> statuses = new ArrayList<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(requests)) {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < requests; i++) {
                results.add(executor.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    return create(guardianId, BODY).andReturn().getResponse().getStatus();
                }));
            }
            for (Future<Integer> result : results) {
                statuses.add(result.get(20, TimeUnit.SECONDS));
            }
        }

        assertThat(statuses).containsExactlyInAnyOrder(201, 409, 409, 409, 409);
        assertThat(savedChildren(guardianId)).hasSize(1);
    }

    @Test
    void 필수_약관에_동의하지_않았으면_409다() throws Exception {
        saveNotice(guardianId, "SENT");

        expectConsentRequired();
    }

    @Test
    void 메일을_보낸_적이_없으면_409다() throws Exception {
        agreeRequiredTerms(guardianId);

        expectConsentRequired();
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAILED", "PENDING"})
    void 메일_발송에_성공한_적이_없으면_409다(String noticeStatus) throws Exception {
        agreeRequiredTerms(guardianId);
        saveNotice(guardianId, noticeStatus);

        expectConsentRequired();
    }

    @Test
    void 메일_발송에_성공한_뒤_다시_보내기에_실패해도_등록할_수_있다() throws Exception {
        completeGuardianConsent(guardianId);
        saveNotice(guardianId, "FAILED");

        create(guardianId, BODY).andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"name\":\" \",\"birthYear\":2021,\"birthMonth\":5,\"gender\":\"MALE\"}",
            "{\"name\":\"가나다라마바사아자차카\",\"birthYear\":2021,\"birthMonth\":5,\"gender\":\"MALE\"}",
            "{\"name\":\"하\\u0000준\",\"birthYear\":2021,\"birthMonth\":5,\"gender\":\"MALE\"}",
            "{\"name\":\"하준\",\"birthYear\":1899,\"birthMonth\":5,\"gender\":\"MALE\"}",
            "{\"name\":\"하준\",\"birthYear\":99999,\"birthMonth\":5,\"gender\":\"MALE\"}",
            "{\"name\":\"하준\",\"birthYear\":2021,\"birthMonth\":13,\"gender\":\"MALE\"}",
            "{\"name\":\"하준\",\"birthYear\":\"이천\",\"birthMonth\":5,\"gender\":\"MALE\"}",
            "{\"name\":\"하준\",\"birthYear\":2021.5,\"birthMonth\":5,\"gender\":\"MALE\"}",
            "{\"name\":\"하준\",\"birthYear\":2021,\"birthMonth\":12.9,\"gender\":\"MALE\"}",
            "{\"name\":\"하준\",\"birthYear\":2021,\"birthMonth\":5,\"gender\":0}",
            "{\"name\":\"하준\",\"birthYear\":2021,\"birthMonth\":5}",
            "{\"name\":\"하준\",\"birthYear\":2021,\"birthMonth\":5,\"gender\":\"BOY\"}"
    })
    void 입력값이_올바르지_않으면_400이고_저장하지_않는다(String body) throws Exception {
        completeGuardianConsent(guardianId);

        expectRejected(body, 400, "COMMON_400_002", "입력값이 올바르지 않습니다.");

        assertThat(savedChildren(guardianId)).isEmpty();
    }

    @Test
    void 활성_상태가_아닌_보호자는_401이고_저장하지_않는다() throws Exception {
        guardianId = saveGuardian("WITHDRAWN");
        completeGuardianConsent(guardianId);

        expectRejected(BODY, 401, "AUTH_401_008", "로그인이 필요합니다.");

        assertThat(savedChildren(guardianId)).isEmpty();
    }

    @Test
    void 로그인하지_않으면_아이를_등록할_수_없다() throws Exception {
        mockMvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());
    }

    private ResultActions create(Long loginGuardianId, String body) throws Exception {
        return mockMvc.perform(post(PATH)
                .with(jwt().jwt(token -> token.subject(loginGuardianId.toString())))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private void expectConsentRequired() throws Exception {
        expectRejected(BODY, 409, "CHILD_409_002", "보호자 동의를 먼저 진행해 주세요.");
        assertThat(savedChildren(guardianId)).isEmpty();
    }

    private void expectRejected(String body, int status, String code, String message) throws Exception {
        create(guardianId, body)
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(jsonPath("$.error.code").value(code))
                .andExpect(jsonPath("$.error.message").value(message));
    }

    private void completeGuardianConsent(Long id) {
        agreeRequiredTerms(id);
        saveNotice(id, "SENT");
    }

    private void agreeRequiredTerms(Long id) {
        for (String purpose : List.of("SERVICE", "GUARDIAN_PRIVACY", "CHILD_PRIVACY", "EXTERNAL_AI")) {
            jdbcTemplate.update("""
                    INSERT INTO consent_event (guardian_id, purpose, policy_version, decision, created_at)
                    VALUES (?, ?, '1.0', 'AGREED', now())
                    """, id, purpose);
        }
    }

    private void saveNotice(Long id, String noticeStatus) {
        jdbcTemplate.update("""
                INSERT INTO guardian_notice (guardian_id, channel, recipient_email, status,
                                             legal_guardian_checked_at, sent_at, created_at, updated_at)
                VALUES (?, 'EMAIL', 'parent@example.com', ?, now(),
                        CASE WHEN ? = 'SENT' THEN now() END, now(), now())
                """, id, noticeStatus, noticeStatus);
    }

    private List<String> savedChildren(Long id) {
        return jdbcTemplate.queryForList("""
                SELECT nickname || ' ' || birth_year || ' ' || birth_month || ' ' || gender FROM child
                WHERE guardian_id = ?
                """, String.class, id);
    }

    private Long saveGuardian(String guardianStatus) {
        Long id = jdbcTemplate.queryForObject("""
                INSERT INTO guardian (provider, subject, status, created_at, updated_at)
                VALUES ('google', ?, ?, now(), now()) RETURNING id
                """, Long.class, UUID.randomUUID().toString(), guardianStatus);
        guardianIds.add(id);
        return id;
    }
}
