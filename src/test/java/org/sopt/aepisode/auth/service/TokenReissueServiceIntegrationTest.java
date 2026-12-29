package org.sopt.aepisode.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.sopt.aepisode.auth.domain.AuthSession;
import org.sopt.aepisode.auth.domain.RefreshToken;
import org.sopt.aepisode.auth.domain.RefreshTokenStatus;
import org.sopt.aepisode.auth.dto.TokenPair;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.auth.exception.RefreshTokenReuseException;
import org.sopt.aepisode.auth.repository.AuthSessionRepository;
import org.sopt.aepisode.auth.repository.RefreshTokenRepository;
import org.sopt.aepisode.global.config.JpaAuditingConfig;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.guardian.service.GuardianService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtEncodingException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
@Import({JpaAuditingConfig.class, TokenReissueService.class, AuthSessionService.class, RefreshTokenService.class,
		GuardianService.class})
@ActiveProfiles("test")
class TokenReissueServiceIntegrationTest {

	@Autowired
	private TokenReissueService tokenReissueService;

	@Autowired
	private AuthSessionService authSessionService;

	@Autowired
	private RefreshTokenService refreshTokenService;

	@Autowired
	private AuthSessionRepository authSessionRepository;

	@Autowired
	private RefreshTokenRepository refreshTokenRepository;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@MockitoBean
	private AccessTokenService accessTokenService;

	@Test
	void Refresh_Token을_교체하면_새_토큰을_활성화하고_세션_만료_시각도_연장한다() {
		Fixture fixture = createFixture();
		UUID requestId = UUID.randomUUID();
		when(accessTokenService.issueAccessToken(fixture.guardianId(), fixture.sessionId())).thenReturn("test-access-token");
		entityManager.clear();

		TokenPair tokens = tokenReissueService.reissue(fixture.refreshToken(), requestId);
		entityManager.flush();
		entityManager.clear();

		RefreshToken previous = findToken(fixture.refreshToken());
		RefreshToken replacement = findToken(tokens.refreshToken());
		AuthSession session = authSessionRepository.findById(fixture.sessionId()).orElseThrow();
		assertThat(previous.getStatus()).isEqualTo(RefreshTokenStatus.USED);
		assertThat(previous.getRotationRequestId()).isEqualTo(requestId);
		assertThat(previous.getReplacedById()).isEqualTo(replacement.getId());
		assertThat(previous.getUsedAt()).isEqualTo(replacement.getIssuedAt());
		assertThat(replacement.getStatus()).isEqualTo(RefreshTokenStatus.ACTIVE);
		assertThat(replacement.getExpiresAt())
				.isEqualTo(refreshTokenService.calculateExpiresAt(replacement.getIssuedAt()))
				.isAfter(previous.getExpiresAt());
		assertThat(session.getExpiresAt()).isEqualTo(replacement.getExpiresAt());
		assertThat(refreshTokenRepository.findAllBySessionIdAndStatus(fixture.sessionId(), RefreshTokenStatus.ACTIVE))
				.extracting(RefreshToken::getId)
				.containsExactly(replacement.getId());
	}

	@Test
	void 동일한_재발급_요청을_재시도하면_기존_후속_토큰을_폐기하고_만료_시각을_유지한다() {
		Fixture fixture = createFixture();
		UUID requestId = UUID.randomUUID();
		when(accessTokenService.issueAccessToken(fixture.guardianId(), fixture.sessionId())).thenReturn("test-access-token");
		entityManager.clear();

		TokenPair first = tokenReissueService.reissue(fixture.refreshToken(), requestId);
		entityManager.flush();
		entityManager.clear();
		Instant usedAt = findToken(fixture.refreshToken()).getUsedAt();
		Instant expiresAt = findToken(first.refreshToken()).getExpiresAt();
		entityManager.clear();

		TokenPair recovered = tokenReissueService.reissue(fixture.refreshToken(), requestId);
		entityManager.flush();
		entityManager.clear();

		RefreshToken previous = findToken(fixture.refreshToken());
		RefreshToken firstSuccessor = findToken(first.refreshToken());
		RefreshToken replacement = findToken(recovered.refreshToken());
		AuthSession session = authSessionRepository.findById(fixture.sessionId()).orElseThrow();
		assertThat(previous.getStatus()).isEqualTo(RefreshTokenStatus.USED);
		assertThat(previous.getUsedAt()).isEqualTo(usedAt);
		assertThat(previous.getRotationRequestId()).isEqualTo(requestId);
		assertThat(previous.getReuseDetectedAt()).isNull();
		assertThat(previous.getReplacedById()).isEqualTo(replacement.getId());
		assertThat(firstSuccessor.getStatus()).isEqualTo(RefreshTokenStatus.REVOKED);
		assertThat(replacement.getStatus()).isEqualTo(RefreshTokenStatus.ACTIVE);
		assertThat(replacement.getExpiresAt()).isEqualTo(expiresAt);
		assertThat(session.getExpiresAt()).isEqualTo(expiresAt);
		assertThat(session.isRevoked()).isFalse();
		assertThat(refreshTokenRepository.findAllBySessionIdAndStatus(fixture.sessionId(), RefreshTokenStatus.ACTIVE))
				.extracting(RefreshToken::getId)
				.containsExactly(replacement.getId());
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void 재발급_도중_Access_Token_발급이_실패하면_기존_토큰과_세션_만료_시각을_유지한다() {
		Fixture fixture = new TransactionTemplate(transactionManager).execute(status -> createFixture());
		try {
			Instant originalExpiresAt = authSessionRepository.findById(fixture.sessionId()).orElseThrow().getExpiresAt();
			when(accessTokenService.issueAccessToken(fixture.guardianId(), fixture.sessionId()))
					.thenThrow(new JwtEncodingException("Access Token 발급 실패"));

			assertThatThrownBy(() -> tokenReissueService.reissue(fixture.refreshToken(), UUID.randomUUID()))
					.isInstanceOf(JwtEncodingException.class);

			RefreshToken previous = findToken(fixture.refreshToken());
			AuthSession session = authSessionRepository.findById(fixture.sessionId()).orElseThrow();
			assertThat(previous.getStatus()).isEqualTo(RefreshTokenStatus.ACTIVE);
			assertThat(previous.getUsedAt()).isNull();
			assertThat(previous.getRotationRequestId()).isNull();
			assertThat(previous.getReplacedById()).isNull();
			assertThat(session.getExpiresAt()).isEqualTo(originalExpiresAt);
			assertThat(refreshTokenRepository.findAllBySessionIdAndStatus(fixture.sessionId(), RefreshTokenStatus.ACTIVE))
					.extracting(RefreshToken::getId)
					.containsExactly(previous.getId());
		} finally {
			deleteFixture(fixture);
		}
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void 재시도_도중_Access_Token_발급이_실패하면_기존_후속_토큰이_유지된다() {
		Fixture fixture = new TransactionTemplate(transactionManager).execute(status -> createFixture());
		try {
			UUID requestId = UUID.randomUUID();
			when(accessTokenService.issueAccessToken(fixture.guardianId(), fixture.sessionId()))
					.thenReturn("test-access-token")
					.thenThrow(new JwtEncodingException("Access Token 발급 실패"));
			TokenPair first = tokenReissueService.reissue(fixture.refreshToken(), requestId);
			Instant expiresAt = findToken(first.refreshToken()).getExpiresAt();

			assertThatThrownBy(() -> tokenReissueService.reissue(fixture.refreshToken(), requestId))
					.isInstanceOf(JwtEncodingException.class);

			RefreshToken previous = findToken(fixture.refreshToken());
			RefreshToken firstSuccessor = findToken(first.refreshToken());
			AuthSession session = authSessionRepository.findById(fixture.sessionId()).orElseThrow();
			assertThat(previous.getReplacedById()).isEqualTo(firstSuccessor.getId());
			assertThat(firstSuccessor.getStatus()).isEqualTo(RefreshTokenStatus.ACTIVE);
			assertThat(session.getExpiresAt()).isEqualTo(expiresAt);
			assertThat(session.isRevoked()).isFalse();
			assertThat(refreshTokenRepository.findAllBySessionIdAndStatus(fixture.sessionId(), RefreshTokenStatus.ACTIVE))
					.extracting(RefreshToken::getId)
					.containsExactly(firstSuccessor.getId());
		} finally {
			deleteFixture(fixture);
		}
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void 서로_다른_requestId로_동시_재발급하면_재사용을_탐지하고_세션을_폐기한다() throws Exception {
		Fixture fixture = new TransactionTemplate(transactionManager).execute(status -> createFixture());
		CountDownLatch firstSigningStarted = new CountDownLatch(1);
		CountDownLatch releaseFirstSigning = new CountDownLatch(1);
		CountDownLatch secondRequestStarted = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			when(accessTokenService.issueAccessToken(fixture.guardianId(), fixture.sessionId())).thenAnswer(invocation -> {
				firstSigningStarted.countDown();
				if (!releaseFirstSigning.await(10, TimeUnit.SECONDS)) {
					throw new IllegalStateException("첫 번째 재발급 응답 대기 시간 초과");
				}
				return "test-access-token";
			});

			Future<TokenPair> first = executor.submit(() ->
					tokenReissueService.reissue(fixture.refreshToken(), UUID.randomUUID()));
			assertThat(firstSigningStarted.await(10, TimeUnit.SECONDS)).isTrue();

			Future<TokenPair> second = executor.submit(() -> {
				secondRequestStarted.countDown();
				return tokenReissueService.reissue(fixture.refreshToken(), UUID.randomUUID());
			});
			assertThat(secondRequestStarted.await(10, TimeUnit.SECONDS)).isTrue();
			assertThatThrownBy(() -> second.get(200, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);

			releaseFirstSigning.countDown();
			TokenPair tokens = first.get(10, TimeUnit.SECONDS);
			assertThatThrownBy(() -> second.get(10, TimeUnit.SECONDS))
					.isInstanceOfSatisfying(ExecutionException.class, exception ->
							assertThat(exception.getCause()).isInstanceOfSatisfying(RefreshTokenReuseException.class,
									reuseException -> assertThat(reuseException.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_REFRESH_TOKEN)));

			RefreshToken previous = findToken(fixture.refreshToken());
			RefreshToken replacement = findToken(tokens.refreshToken());
			AuthSession session = authSessionRepository.findById(fixture.sessionId()).orElseThrow();
			assertThat(previous.getStatus()).isEqualTo(RefreshTokenStatus.USED);
			assertThat(previous.getReplacedById()).isEqualTo(replacement.getId());
			assertThat(previous.getReuseDetectedAt()).isNotNull();
			assertThat(replacement.getStatus()).isEqualTo(RefreshTokenStatus.REVOKED);
			assertThat(session.getRevokedAt()).isEqualTo(previous.getReuseDetectedAt());
			assertThat(session.getRevokeReason()).isEqualTo("REUSE_DETECTED");
			assertThat(session.getExpiresAt()).isEqualTo(replacement.getExpiresAt());
			assertThat(refreshTokenRepository.findAllBySessionIdAndStatus(fixture.sessionId(), RefreshTokenStatus.ACTIVE))
					.isEmpty();
			verify(accessTokenService).issueAccessToken(fixture.guardianId(), fixture.sessionId());
		} finally {
			releaseFirstSigning.countDown();
			executor.shutdownNow();
			try {
				assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
			} finally {
				deleteFixture(fixture);
			}
		}
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void 재발급_중_세션을_무효화하면_새로_발급된_RT까지_폐기한다(boolean allSessions) throws Exception {
		Fixture fixture = new TransactionTemplate(transactionManager).execute(status -> createFixture());
		CountDownLatch signingStarted = new CountDownLatch(1);
		CountDownLatch releaseSigning = new CountDownLatch(1);
		CountDownLatch logoutStarted = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			when(accessTokenService.issueAccessToken(fixture.guardianId(), fixture.sessionId())).thenAnswer(invocation -> {
				signingStarted.countDown();
				if (!releaseSigning.await(10, TimeUnit.SECONDS)) {
					throw new IllegalStateException("재발급 응답 대기 시간 초과");
				}
				return "test-access-token";
			});
			Future<TokenPair> reissue = executor.submit(() ->
					tokenReissueService.reissue(fixture.refreshToken(), UUID.randomUUID()));
			assertThat(signingStarted.await(10, TimeUnit.SECONDS)).isTrue();
			Future<?> logout = executor.submit(() -> {
				logoutStarted.countDown();
				revokeSessions(fixture, allSessions);
			});
			assertThat(logoutStarted.await(10, TimeUnit.SECONDS)).isTrue();
			assertThatThrownBy(() -> logout.get(200, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);

			releaseSigning.countDown();
			TokenPair tokens = reissue.get(10, TimeUnit.SECONDS);
			logout.get(10, TimeUnit.SECONDS);

			RefreshToken previous = findToken(fixture.refreshToken());
			assertThat(previous.getStatus()).isEqualTo(RefreshTokenStatus.USED);
			assertThat(previous.getReuseDetectedAt()).isNull();
			assertThat(findToken(tokens.refreshToken()).getStatus()).isEqualTo(RefreshTokenStatus.REVOKED);
			assertThat(authSessionRepository.findById(fixture.sessionId()).orElseThrow().getRevokeReason())
					.isEqualTo(allSessions ? "ALL_SESSIONS_REVOKED" : "LOGOUT");
			assertThat(authSessionService.isActiveSession(fixture.sessionId(), fixture.guardianId())).isFalse();
			assertThat(refreshTokenRepository.findAllBySessionIdAndStatus(fixture.sessionId(), RefreshTokenStatus.ACTIVE))
					.isEmpty();
		} finally {
			releaseSigning.countDown();
			executor.shutdownNow();
			try {
				assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
			} finally {
				deleteFixture(fixture);
			}
		}
	}

	@Test
	void 재발급_재시도로_이미_폐기된_RT를_제출해도_같은_세션을_로그아웃할_수_있다() {
		Fixture fixture = createFixture();
		UUID requestId = UUID.randomUUID();
		when(accessTokenService.issueAccessToken(fixture.guardianId(), fixture.sessionId())).thenReturn("test-access-token");
		entityManager.clear();

		TokenPair first = tokenReissueService.reissue(fixture.refreshToken(), requestId);
		entityManager.flush();
		entityManager.clear();
		TokenPair recovered = tokenReissueService.reissue(fixture.refreshToken(), requestId);
		entityManager.flush();
		entityManager.clear();
		assertThat(findToken(first.refreshToken()).getStatus()).isEqualTo(RefreshTokenStatus.REVOKED);
		entityManager.clear();

		authSessionService.logout(fixture.guardianId(), fixture.sessionId(), first.refreshToken());
		entityManager.flush();
		entityManager.clear();

		assertThat(authSessionService.isActiveSession(fixture.sessionId(), fixture.guardianId())).isFalse();
		assertThat(findToken(first.refreshToken()).getStatus()).isEqualTo(RefreshTokenStatus.REVOKED);
		assertThat(findToken(recovered.refreshToken()).getStatus()).isEqualTo(RefreshTokenStatus.REVOKED);
		assertThat(findToken(fixture.refreshToken()).getStatus()).isEqualTo(RefreshTokenStatus.USED);
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void 세션_무효화_중_재발급을_요청하면_새_토큰을_발급하지_않는다(boolean allSessions) throws Exception {
		Fixture fixture = new TransactionTemplate(transactionManager).execute(status -> createFixture());
		CountDownLatch logoutProcessed = new CountDownLatch(1);
		CountDownLatch releaseLogout = new CountDownLatch(1);
		CountDownLatch reissueStarted = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Future<?> logout = executor.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
				revokeSessions(fixture, allSessions);
				logoutProcessed.countDown();
				try {
					if (!releaseLogout.await(10, TimeUnit.SECONDS)) {
						throw new IllegalStateException("로그아웃 커밋 대기 시간 초과");
					}
				} catch (InterruptedException exception) {
					Thread.currentThread().interrupt();
					throw new IllegalStateException(exception);
				}
			}));
			assertThat(logoutProcessed.await(10, TimeUnit.SECONDS)).isTrue();
			Future<TokenPair> reissue = executor.submit(() -> {
				reissueStarted.countDown();
				return tokenReissueService.reissue(fixture.refreshToken(), UUID.randomUUID());
			});
			assertThat(reissueStarted.await(10, TimeUnit.SECONDS)).isTrue();
			assertThatThrownBy(() -> reissue.get(200, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);

			releaseLogout.countDown();
			logout.get(10, TimeUnit.SECONDS);
			assertThatThrownBy(() -> reissue.get(10, TimeUnit.SECONDS))
					.isInstanceOfSatisfying(ExecutionException.class, exception ->
							assertThat(exception.getCause()).isInstanceOfSatisfying(BusinessException.class,
									businessException -> assertThat(businessException.getErrorCode())
											.isEqualTo(AuthErrorCode.INVALID_REFRESH_TOKEN)));
			assertThat(findToken(fixture.refreshToken()).getStatus()).isEqualTo(RefreshTokenStatus.REVOKED);
			assertThat(authSessionService.isActiveSession(fixture.sessionId(), fixture.guardianId())).isFalse();
			assertThat(refreshTokenRepository.findAllBySessionIdAndStatus(fixture.sessionId(), RefreshTokenStatus.ACTIVE))
					.isEmpty();
		} finally {
			releaseLogout.countDown();
			executor.shutdownNow();
			try {
				assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
			} finally {
				deleteFixture(fixture);
			}
		}
	}

	private void revokeSessions(Fixture fixture, boolean allSessions) {
		if (allSessions) {
			authSessionService.revokeAllSessions(fixture.guardianId());
		} else {
			authSessionService.logout(fixture.guardianId(), fixture.sessionId(), fixture.refreshToken());
		}
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void 전체_세션_무효화_후_상위_트랜잭션이_롤백되면_세션과_RT도_복구된다() {
		Fixture fixture = new TransactionTemplate(transactionManager).execute(status -> createFixture());
		try {
			new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
				authSessionService.revokeAllSessions(fixture.guardianId());
				entityManager.flush();
				entityManager.clear();
				assertThat(authSessionService.isActiveSession(fixture.sessionId(), fixture.guardianId())).isFalse();
				assertThat(findToken(fixture.refreshToken()).getStatus()).isEqualTo(RefreshTokenStatus.REVOKED);
				status.setRollbackOnly();
			});

			assertThat(authSessionService.isActiveSession(fixture.sessionId(), fixture.guardianId())).isTrue();
			assertThat(findToken(fixture.refreshToken()).getStatus()).isEqualTo(RefreshTokenStatus.ACTIVE);
		} finally {
			deleteFixture(fixture);
		}
	}

	private Fixture createFixture() {
		Long guardianId = jdbc.queryForObject("""
				INSERT INTO guardian (provider, subject, status, created_at, updated_at)
				VALUES ('GOOGLE', ?, 'ACTIVE', now(), now()) RETURNING id
				""", Long.class, UUID.randomUUID().toString());
		Instant issuedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		Instant expiresAt = issuedAt.plusSeconds(3600);
		AuthSession session = authSessionRepository.saveAndFlush(new AuthSession(guardianId, expiresAt));
		String refreshToken = refreshTokenService.generateRefreshToken();
		String tokenHash = refreshTokenService.hashRefreshToken(refreshToken);
		refreshTokenRepository.saveAndFlush(new RefreshToken(session.getId(), tokenHash, issuedAt, expiresAt));
		return new Fixture(guardianId, session.getId(), refreshToken);
	}

	private RefreshToken findToken(String refreshToken) {
		return refreshTokenRepository.findByTokenHash(refreshTokenService.hashRefreshToken(refreshToken)).orElseThrow();
	}

	private void deleteFixture(Fixture fixture) {
		new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
			jdbc.update("DELETE FROM refresh_token WHERE session_id = ?", fixture.sessionId());
			jdbc.update("DELETE FROM auth_session WHERE id = ?", fixture.sessionId());
			jdbc.update("DELETE FROM guardian WHERE id = ?", fixture.guardianId());
		});
	}

	private record Fixture(Long guardianId, UUID sessionId, String refreshToken) {
	}
}
