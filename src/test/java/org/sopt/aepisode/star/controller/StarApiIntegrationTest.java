package org.sopt.aepisode.star.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.star.exception.StarErrorCode;
import org.sopt.aepisode.star.service.StarService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 동시 요청이 따로 커밋하므로 테스트 트랜잭션을 쓰지 않고 직접 지운다.
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class StarApiIntegrationTest {

	private static final String PATH = "/api/v1/stars";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private StarService starService;

	@MockitoBean
	private Clock clock;

	private final List<Long> guardianIds = new ArrayList<>();
	private Long guardianId;

	@BeforeEach
	void setUp() {
		when(clock.getZone()).thenReturn(ZoneId.of("Asia/Seoul"));
		setTime("2027-01-01T10:00:00+09:00");
		guardianId = saveGuardian("ACTIVE");
	}

	@AfterEach
	void tearDown() {
		for (Long id : guardianIds) {
			jdbcTemplate.update("DELETE FROM star_entry WHERE guardian_id = ?", id);
			jdbcTemplate.update("DELETE FROM guardian WHERE id = ?", id);
		}
	}

	@Test
	void 처음_조회하면_별_1개와_다음_지급_시간을_준다() throws Exception {
		getStars(guardianId)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.balance").value(1))
				.andExpect(jsonPath("$.data.nextRefillAt").value("2027-01-02T00:00:00+09:00"))
				.andExpect(jsonPath("$.error").value(nullValue()));
	}

	@Test
	void 같은_날_다시_조회해도_별을_더_주지_않는다() throws Exception {
		getStars(guardianId);
		saveEntry(guardianId, "USE", -1);

		getStars(guardianId).andExpect(jsonPath("$.data.balance").value(0));
		assertThat(deltas(guardianId)).containsExactly(1, -1);
	}

	@Test
	void 한국_시간_자정이_지나야_다음_별을_준다() throws Exception {
		getStars(guardianId);
		saveEntry(guardianId, "USE", -1);

		setTime("2027-01-01T23:59:59+09:00");
		getStars(guardianId).andExpect(jsonPath("$.data.balance").value(0));

		setTime("2027-01-02T00:00:00+09:00");
		getStars(guardianId)
				.andExpect(jsonPath("$.data.balance").value(1))
				.andExpect(jsonPath("$.data.nextRefillAt").value("2027-01-03T00:00:00+09:00"));
	}

	@Test
	void 쓰지_않은_별은_소멸하고_1개만_남는다() throws Exception {
		getStars(guardianId);

		setTime("2027-01-05T09:00:00+09:00");

		getStars(guardianId).andExpect(jsonPath("$.data.balance").value(1));
		assertThat(deltas(guardianId)).containsExactly(1, -1, 1);
	}

	@Test
	void 반환으로_2개가_된_별도_다음_자정에_1개로_맞춘다() throws Exception {
		getStars(guardianId);
		saveEntry(guardianId, "REFUND", 1);
		getStars(guardianId).andExpect(jsonPath("$.data.balance").value(2));

		setTime("2027-01-02T00:00:00+09:00");

		getStars(guardianId).andExpect(jsonPath("$.data.balance").value(1));
		assertThat(deltas(guardianId)).containsExactly(1, 1, -2, 1);
	}

	@Test
	void 동시에_조회해도_별은_한_번만_준다() throws Exception {
		int requests = 8;
		CyclicBarrier start = new CyclicBarrier(requests);
		Callable<Long> request = () -> {
			start.await(10, TimeUnit.SECONDS);
			return starService.getStars(guardianId).balance();
		};

		try (ExecutorService executor = Executors.newFixedThreadPool(requests)) {
			List<Future<Long>> results = new ArrayList<>();
			for (int i = 0; i < requests; i++) {
				results.add(executor.submit(request));
			}
			for (Future<Long> result : results) {
				assertThat(result.get(20, TimeUnit.SECONDS)).isEqualTo(1);
			}
		}

		assertThat(deltas(guardianId)).containsExactly(1);
	}

	@Test
	void 별을_확인할_때도_오늘_별을_먼저_준다() {
		starService.checkHasStar(guardianId);

		assertThat(deltas(guardianId)).containsExactly(1);
	}

	@Test
	void 오늘_별을_다_썼으면_별_확인에_실패한다() {
		starService.checkHasStar(guardianId);
		saveEntry(guardianId, "USE", -1);

		assertThatThrownBy(() -> starService.checkHasStar(guardianId))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(StarErrorCode.NO_STAR));
	}

	@Test
	void 다른_보호자의_별은_세지_않는다() throws Exception {
		Long other = saveGuardian("ACTIVE");
		getStars(other);
		saveEntry(other, "REFUND", 1);

		getStars(guardianId).andExpect(jsonPath("$.data.balance").value(1));
	}

	@Test
	void 활성_상태가_아닌_보호자에게는_별을_주지_않는다() {
		Long inactive = saveGuardian("WITHDRAWN");

		assertThatThrownBy(() -> starService.getStars(inactive))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_LOGIN));
		assertThat(deltas(inactive)).isEmpty();
	}

	@Test
	void 로그인하지_않으면_401이다() throws Exception {
		mockMvc.perform(get(PATH)).andExpect(status().isUnauthorized());
	}

	private ResultActions getStars(Long guardian) throws Exception {
		return mockMvc.perform(get(PATH).with(jwt().jwt(token -> token.subject(guardian.toString()))));
	}

	private void setTime(String time) {
		Instant instant = OffsetDateTime.parse(time).toInstant();
		when(clock.instant()).thenReturn(instant);
	}

	private List<Integer> deltas(Long guardian) {
		return jdbcTemplate.queryForList(
				"SELECT delta FROM star_entry WHERE guardian_id = ? ORDER BY id", Integer.class, guardian);
	}

	private Long saveGuardian(String status) {
		Long id = jdbcTemplate.queryForObject("""
				INSERT INTO guardian (provider, subject, status, created_at, updated_at)
				VALUES ('google', ?, ?, now(), now()) RETURNING id
				""", Long.class, UUID.randomUUID().toString(), status);
		guardianIds.add(id);
		return id;
	}

	private void saveEntry(Long guardian, String type, int delta) {
		jdbcTemplate.update("""
				INSERT INTO star_entry (guardian_id, entry_type, delta, business_date, event_key, created_at)
				VALUES (?, ?, ?, current_date, ?, now())
				""", guardian, type, delta, UUID.randomUUID().toString());
	}
}
