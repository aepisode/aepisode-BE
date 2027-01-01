package org.sopt.aepisode.consent.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.hamcrest.Matchers.blankOrNullString;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.sopt.aepisode.consent.dto.request.SaveConsentsRequest.Agreement;
import org.sopt.aepisode.consent.service.ConsentService;
import org.sopt.aepisode.consent.service.RequiredTermsConsentReader;
import org.sopt.aepisode.consent.service.TermsConsentService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 동시 요청이 따로 커밋하므로 테스트 트랜잭션을 쓰지 않고 직접 지운다.
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TermsConsentApiIntegrationTest {

	private static final String ALL_AGREED = body("1:true", "2:true", "3:true", "4:true", "5:true");
	private static final String MARKETING_DECLINED = body("1:true", "2:true", "3:true", "4:true", "5:false");

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TermsConsentService termsConsentService;

	@Autowired
	private RequiredTermsConsentReader requiredTermsConsentReader;

	@Autowired
	private ConsentService consentService;

	private final List<Long> guardianIds = new ArrayList<>();
	private Long guardianId;

	@BeforeEach
	void setUp() {
		guardianId = saveGuardian("ACTIVE");
	}

	@AfterEach
	void tearDown() {
		for (Long id : guardianIds) {
			jdbcTemplate.update("DELETE FROM consent_event WHERE guardian_id = ?", id);
			jdbcTemplate.update("DELETE FROM guardian WHERE id = ?", id);
		}
	}

	@Test
	void 로그인하지_않아도_약관을_정해진_순서로_조회한다() throws Exception {
		mockMvc.perform(get("/api/v1/terms"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.terms[*].type").value(contains("SERVICE", "GUARDIAN_PRIVACY", "CHILD_PRIVACY",
						"EXTERNAL_AI", "MARKETING", "PRIVACY_POLICY")))
				.andExpect(jsonPath("$.data.terms[*].required").value(contains(true, true, true, true, false, false)))
				.andExpect(jsonPath("$.data.terms[0].termsId").value(1))
				.andExpect(jsonPath("$.data.terms[0].title").value("서비스 이용약관"))
				.andExpect(jsonPath("$.data.terms[0].version").value("1.0"))
				.andExpect(jsonPath("$.data.terms[*].detailUrl").value(everyItem(not(blankOrNullString()))))
				.andExpect(jsonPath("$.error").value(nullValue()));
	}

	@Test
	void 쓸_수_없는_토큰을_함께_보내도_약관을_조회할_수_있다() throws Exception {
		mockMvc.perform(get("/api/v1/terms").header(HttpHeaders.AUTHORIZATION, "Bearer expired"))
				.andExpect(status().isOk());
	}

	@Test
	void 동의를_저장하면_약관별_결정과_버전을_남기고_다음_단계를_준다() throws Exception {
		save(MARKETING_DECLINED)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.onboardingStep").value("GUARDIAN_EMAIL"));

		assertThat(savedConsents()).containsExactlyInAnyOrder("SERVICE 1.0 AGREED", "GUARDIAN_PRIVACY 1.0 AGREED",
				"CHILD_PRIVACY 1.0 AGREED", "EXTERNAL_AI 1.0 AGREED", "MARKETING 1.0 DECLINED");
	}

	@Test
	void 동의를_저장하면_보호자_메일과_대본_생성의_동의_확인을_통과한다() throws Exception {
		assertThat(requiredTermsConsentReader.hasCompletedRequiredTerms(guardianId)).isFalse();

		save(MARKETING_DECLINED).andExpect(status().isOk());

		assertThat(requiredTermsConsentReader.hasCompletedRequiredTerms(guardianId)).isTrue();
		assertThatCode(() -> consentService.checkExternalAiConsent(guardianId)).doesNotThrowAnyException();
	}

	@Test
	void 필수_동의_하나를_거둔_상태면_필수_약관_동의를_마치지_않은_것으로_본다() throws Exception {
		save(ALL_AGREED).andExpect(status().isOk());
		jdbcTemplate.update("""
				INSERT INTO consent_event (guardian_id, purpose, policy_version, decision, created_at)
				VALUES (?, 'CHILD_PRIVACY', '1.0', 'DECLINED', now() + interval '1 second')
				""", guardianId);

		assertThat(requiredTermsConsentReader.hasCompletedRequiredTerms(guardianId)).isFalse();
	}

	@Test
	void 같은_내용을_다시_보내면_새로_쌓지_않고_성공한다() throws Exception {
		save(ALL_AGREED).andExpect(status().isOk());
		save(ALL_AGREED).andExpect(status().isOk());

		assertThat(savedConsents()).hasSize(5);
	}

	@Test
	void 마케팅_동의만_바꿔_보내면_바뀐_항목만_새로_쌓는다() throws Exception {
		save(ALL_AGREED).andExpect(status().isOk());
		save(MARKETING_DECLINED).andExpect(status().isOk());

		assertThat(savedConsents()).hasSize(6).endsWith("MARKETING 1.0 DECLINED");
	}

	@Test
	void 예전_버전에_동의했으면_새_버전의_동의를_새로_쌓는다() throws Exception {
		jdbcTemplate.update("""
				INSERT INTO consent_event (guardian_id, purpose, policy_version, decision, created_at)
				VALUES (?, 'SERVICE', '0.9', 'AGREED', now() - interval '1 day')
				""", guardianId);

		save(ALL_AGREED).andExpect(status().isOk());

		assertThat(savedConsents()).contains("SERVICE 0.9 AGREED", "SERVICE 1.0 AGREED");
	}

	@Test
	void 동시에_보내도_한_번만_저장한다() throws Exception {
		int requests = 5;
		CyclicBarrier start = new CyclicBarrier(requests);
		List<Agreement> agreements = List.of(new Agreement(1L, true), new Agreement(2L, true),
				new Agreement(3L, true), new Agreement(4L, true), new Agreement(5L, true));

		try (ExecutorService executor = Executors.newFixedThreadPool(requests)) {
			List<Future<?>> results = new ArrayList<>();
			for (int i = 0; i < requests; i++) {
				results.add(executor.submit(() -> {
					start.await(10, TimeUnit.SECONDS);
					return termsConsentService.saveConsents(guardianId, agreements);
				}));
			}
			for (Future<?> result : results) {
				result.get(20, TimeUnit.SECONDS);
			}
		}

		assertThat(savedConsents()).hasSize(5);
	}

	@Test
	void 선택_약관을_보내지_않으면_필수_약관만_저장한다() throws Exception {
		save(body("1:true", "2:true", "3:true", "4:true")).andExpect(status().isOk());

		assertThat(savedConsents()).hasSize(4).noneMatch(consent -> consent.startsWith("MARKETING"));
	}

	@Test
	void 필수_약관을_거절하면_400이고_아무것도_저장하지_않는다() throws Exception {
		expectRejected(body("1:true", "2:true", "3:true", "4:false", "5:true"), 400, "CONSENT_400_001");
	}

	@Test
	void 필수_약관이_요청에_없으면_예전_목록으로_보고_409다() throws Exception {
		expectRejected(body("1:true", "2:true", "3:true", "5:true"), 409, "TERMS_409_001");
		expectRejected(body("1:true", "2:true", "3:false"), 409, "TERMS_409_001");
	}

	@Test
	void 지금_적용_중이_아닌_약관_ID를_보내면_409다() throws Exception {
		expectRejected(body("99:true", "2:true", "3:true", "4:true", "5:true"), 409, "TERMS_409_001");
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"{}",
			"{\"agreements\":[]}",
			"{\"agreements\":[null]}",
			"{\"agreements\":[{\"agreed\":true}]}",
			"{\"agreements\":[{\"termsId\":1}]}"
	})
	void 필수값이_없으면_400이다(String body) throws Exception {
		expectRejected(body, 400, "COMMON_400_002");
	}

	@Test
	void 같은_약관을_두_번_보내거나_동의를_받지_않는_약관을_보내면_400이다() throws Exception {
		expectRejected(body("1:true", "1:false", "2:true", "3:true", "4:true"), 400, "COMMON_400_002");
		expectRejected(body("1:true", "2:true", "3:true", "4:true", "6:true"), 400, "COMMON_400_002");
	}

	@Test
	void 활성_상태가_아닌_보호자의_동의는_저장하지_않는다() throws Exception {
		guardianId = saveGuardian("WITHDRAWN");

		expectRejected(ALL_AGREED, 401, "AUTH_401_008");
	}

	@Test
	void 로그인하지_않으면_동의를_저장할_수_없다() throws Exception {
		mockMvc.perform(post("/api/v1/consents").contentType(MediaType.APPLICATION_JSON).content(ALL_AGREED))
				.andExpect(status().isUnauthorized());
	}

	private ResultActions save(String body) throws Exception {
		return mockMvc.perform(post("/api/v1/consents")
				.with(jwt().jwt(token -> token.subject(guardianId.toString())))
				.contentType(MediaType.APPLICATION_JSON)
				.content(body));
	}

	private void expectRejected(String body, int status, String code) throws Exception {
		save(body)
				.andExpect(status().is(status))
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.error.code").value(code));
		assertThat(savedConsents()).isEmpty();
	}

	private List<String> savedConsents() {
		return jdbcTemplate.queryForList("""
				SELECT purpose || ' ' || policy_version || ' ' || decision FROM consent_event
				WHERE guardian_id = ? ORDER BY id
				""", String.class, guardianId);
	}

	private Long saveGuardian(String status) {
		Long id = jdbcTemplate.queryForObject("""
				INSERT INTO guardian (provider, subject, status, created_at, updated_at)
				VALUES ('google', ?, ?, now(), now()) RETURNING id
				""", Long.class, UUID.randomUUID().toString(), status);
		guardianIds.add(id);
		return id;
	}

	// "약관 ID:동의 여부"를 요청 본문으로 바꾼다.
	private static String body(String... agreements) {
		List<String> items = new ArrayList<>();
		for (String agreement : agreements) {
			String[] parts = agreement.split(":");
			items.add("{\"termsId\":%s,\"agreed\":%s}".formatted(parts[0], parts[1]));
		}
		return "{\"agreements\":[" + String.join(",", items) + "]}";
	}
}
