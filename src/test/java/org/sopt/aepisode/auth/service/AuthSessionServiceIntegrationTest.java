package org.sopt.aepisode.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.sopt.aepisode.auth.domain.AuthSession;
import org.sopt.aepisode.auth.domain.RefreshToken;
import org.sopt.aepisode.auth.domain.RefreshTokenStatus;
import org.sopt.aepisode.auth.domain.SocialCredential;
import org.sopt.aepisode.auth.domain.SocialProvider;
import org.sopt.aepisode.auth.domain.VerifiedSocialLogin;
import org.sopt.aepisode.auth.domain.VerifiedSocialUser;
import org.sopt.aepisode.auth.dto.SocialLoginResult;
import org.sopt.aepisode.auth.dto.TokenPair;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.auth.infrastructure.apple.AppleRefreshTokenCipher;
import org.sopt.aepisode.auth.repository.AuthSessionRepository;
import org.sopt.aepisode.auth.repository.RefreshTokenRepository;
import org.sopt.aepisode.auth.repository.SocialCredentialRepository;
import org.sopt.aepisode.global.config.JpaAuditingConfig;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.guardian.domain.Guardian;
import org.sopt.aepisode.guardian.repository.GuardianRepository;
import org.sopt.aepisode.guardian.service.GuardianService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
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
@Import({JpaAuditingConfig.class, AuthSessionService.class, RefreshTokenService.class, GuardianService.class,
		NonceService.class, AuthSessionServiceIntegrationTest.AppleCipherTestConfig.class})
@ActiveProfiles("test")
class AuthSessionServiceIntegrationTest {

	@Autowired
	private AuthSessionService authSessionService;

	@Autowired
	private RefreshTokenService refreshTokenService;

	@Autowired
	private NonceService nonceService;

	@Autowired
	private AuthSessionRepository authSessionRepository;

	@Autowired
	private RefreshTokenRepository refreshTokenRepository;

	@Autowired
	private GuardianRepository guardianRepository;

	@Autowired
	private SocialCredentialRepository socialCredentialRepository;

	@Autowired
	private AppleRefreshTokenCipher appleRefreshTokenCipher;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@MockitoBean
	private AccessTokenService accessTokenService;

	@Test
	void Apple_Refresh_Token을_저장하고_갱신하면_동일한_인증_정보에_암호문만_변경된다() {
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.APPLE, UUID.randomUUID().toString());
		when(accessTokenService.issueAccessToken(any(Long.class), any(UUID.class))).thenReturn("test-access-token");

		SocialLoginResult firstLogin = loginWithFreshNonce(user, "first-apple-refresh-token");
		entityManager.flush();
		entityManager.clear();

		Long guardianId = findGuardianId(firstLogin);
		SocialCredential first = socialCredentialRepository.findByGuardianIdAndProvider(guardianId, SocialProvider.APPLE)
				.orElseThrow();
		Long credentialId = first.getId();
		String previousEncryptedToken = first.getEncryptedRefreshToken();
		assertThat(previousEncryptedToken).doesNotContain("first-apple-refresh-token");
		assertThat(appleRefreshTokenCipher.decrypt(previousEncryptedToken)).isEqualTo("first-apple-refresh-token");

		SocialLoginResult secondLogin = loginWithFreshNonce(user, "second-apple-refresh-token");
		entityManager.flush();
		entityManager.clear();

		assertThat(findGuardianId(secondLogin)).isEqualTo(guardianId);
		assertThat(socialCredentialRepository.findAllByGuardianId(guardianId)).hasSize(1);
		SocialCredential updated = socialCredentialRepository.findById(credentialId).orElseThrow();
		assertThat(updated.getStatus()).isEqualTo("ACTIVE");
		assertThat(updated.getEncryptedRefreshToken()).isNotEqualTo(previousEncryptedToken);
		assertThat(updated.getEncryptedRefreshToken()).doesNotContain("second-apple-refresh-token");
		assertThat(appleRefreshTokenCipher.decrypt(updated.getEncryptedRefreshToken())).isEqualTo("second-apple-refresh-token");
	}

	@Test
	void 보호자를_삭제해도_보관된_Apple_Refresh_Token을_복호화할_수_있다() {
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.APPLE, UUID.randomUUID().toString());
		when(accessTokenService.issueAccessToken(any(Long.class), any(UUID.class))).thenReturn("test-access-token");

		SocialLoginResult result = loginWithFreshNonce(user);
		entityManager.flush();
		Long guardianId = findGuardianId(result);
		Long credentialId = socialCredentialRepository.findByGuardianIdAndProvider(guardianId, SocialProvider.APPLE)
				.orElseThrow().getId();

		jdbc.update("DELETE FROM guardian WHERE id = ?", guardianId);
		entityManager.clear();

		SocialCredential retained = socialCredentialRepository.findById(credentialId).orElseThrow();
		assertThat(retained.getGuardianId()).isNull();
		assertThat(appleRefreshTokenCipher.decrypt(retained.getEncryptedRefreshToken())).isEqualTo("test-apple-refresh-token");
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void 로그인_트랜잭션이_롤백되면_Apple_인증_정보도_함께_롤백된다() {
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.APPLE, UUID.randomUUID().toString());
		when(accessTokenService.issueAccessToken(any(Long.class), any(UUID.class))).thenReturn("test-access-token");

		Long guardianId = new TransactionTemplate(transactionManager).execute(status -> {
			SocialLoginResult result = loginWithFreshNonce(user);
			entityManager.flush();
			Long id = findGuardianId(result);
			assertThat(socialCredentialRepository.findByGuardianIdAndProvider(id, SocialProvider.APPLE)).isPresent();
			status.setRollbackOnly();
			return id;
		});

		assertThat(guardianRepository.findById(guardianId)).isEmpty();
		assertThat(socialCredentialRepository.findByGuardianIdAndProvider(guardianId, SocialProvider.APPLE)).isEmpty();
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void 기존_트랜잭션_없이_Apple_로그인하면_인증_정보와_로그인_세션이_함께_저장된다() throws Exception {
		String subject = UUID.randomUUID().toString();
		String nonce = nonceService.issueNonce(SocialProvider.APPLE);
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.APPLE, subject);
		when(accessTokenService.issueAccessToken(any(Long.class), any(UUID.class))).thenReturn("test-access-token");

		try {
			SocialLoginResult result = authSessionService.login(new VerifiedSocialLogin(user, nonce, "test-apple-refresh-token"));
			Long guardianId = findGuardianId(result);
			SocialCredential credential = socialCredentialRepository.findByGuardianIdAndProvider(guardianId, SocialProvider.APPLE)
					.orElseThrow();

			assertThat(guardianRepository.findById(guardianId)).isPresent();
			assertThat(appleRefreshTokenCipher.decrypt(credential.getEncryptedRefreshToken())).isEqualTo("test-apple-refresh-token");
			assertThat(authSessionRepository.findAllByGuardianIdAndRevokedAtIsNull(guardianId)).hasSize(1);
			assertThat(findToken(result.refreshToken()).getStatus()).isEqualTo(RefreshTokenStatus.ACTIVE);
			assertThatThrownBy(() -> nonceService.validateIssuedNonce(SocialProvider.APPLE, nonce))
					.isInstanceOfSatisfying(BusinessException.class,
							exception -> assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS));
		} finally {
			jdbc.update("""
					DELETE FROM social_credential WHERE guardian_id IN (
					    SELECT id FROM guardian WHERE provider = 'APPLE' AND subject = ?
					)
					""", subject);
			jdbc.update("DELETE FROM guardian WHERE provider = 'APPLE' AND subject = ?", subject);
			deleteNonce(nonce);
		}
	}

	@Test
	void 처음_로그인하면_보호자를_등록하고_다시_로그인하면_같은_보호자를_사용한다() {
		String subject = UUID.randomUUID().toString();
		String email = "test@example.com";
		when(accessTokenService.issueAccessToken(any(Long.class), any(UUID.class)))
				.thenReturn("test-access-token");

		SocialLoginResult first = loginWithFreshNonce(new VerifiedSocialUser(SocialProvider.APPLE, subject, email));
		SocialLoginResult second = loginWithFreshNonce(new VerifiedSocialUser(SocialProvider.APPLE, subject));
		entityManager.flush();
		entityManager.clear();

		Long guardianId = findGuardianId(first);
		Guardian guardian = guardianRepository.findById(guardianId).orElseThrow();
		assertThat(first.isNewUser()).isTrue();
		assertThat(second.isNewUser()).isFalse();
		assertThat(findGuardianId(second)).isEqualTo(guardianId);
		assertThat(guardian.getProvider()).isEqualTo("APPLE");
		assertThat(guardian.getSubject()).isEqualTo(subject);
		assertThat(guardian.getLoginEmail()).isEqualTo(email);
		assertThat(guardian.isActive()).isTrue();
		assertThat(guardian.getCreatedAt()).isNotNull();
		assertThat(guardian.getUpdatedAt()).isNotNull();
		assertThat(first.refreshToken()).isNotEqualTo(second.refreshToken());
		assertThat(socialCredentialRepository.findAllByGuardianId(guardianId)).hasSize(1);
		assertThat(appleRefreshTokenCipher.decrypt(
				socialCredentialRepository.findByGuardianIdAndProvider(guardianId, SocialProvider.APPLE)
						.orElseThrow().getEncryptedRefreshToken())).isEqualTo("test-apple-refresh-token");
	}

	@Test
	void 소셜_제공자가_다르면_식별자와_이메일이_같아도_별도_보호자로_등록한다() {
		String subject = UUID.randomUUID().toString();
		String email = "test@example.com";
		when(accessTokenService.issueAccessToken(any(Long.class), any(UUID.class)))
				.thenReturn("test-access-token");

		SocialLoginResult google = loginWithFreshNonce(new VerifiedSocialUser(SocialProvider.GOOGLE, subject, email));
		SocialLoginResult apple = loginWithFreshNonce(new VerifiedSocialUser(SocialProvider.APPLE, subject, email));

		assertThat(google.isNewUser()).isTrue();
		assertThat(apple.isNewUser()).isTrue();
		assertThat(findGuardianId(google)).isNotEqualTo(findGuardianId(apple));
		assertThat(socialCredentialRepository.findAllByGuardianId(findGuardianId(google))).isEmpty();
		assertThat(socialCredentialRepository.findAllByGuardianId(findGuardianId(apple))).hasSize(1);
	}

	@Test
	void 기존_보호자가_새로운_이메일로_로그인하면_이메일을_갱신한다() {
		String subject = UUID.randomUUID().toString();
		when(accessTokenService.issueAccessToken(any(Long.class), any(UUID.class)))
				.thenReturn("test-access-token");
		SocialLoginResult first = loginWithFreshNonce(new VerifiedSocialUser(SocialProvider.GOOGLE, subject));

		SocialLoginResult second = loginWithFreshNonce(
				new VerifiedSocialUser(SocialProvider.GOOGLE, subject, "test@example.com"));
		entityManager.flush();
		entityManager.clear();

		assertThat(second.isNewUser()).isFalse();
		assertThat(findGuardianId(first)).isEqualTo(findGuardianId(second));
		assertThat(guardianRepository.findById(findGuardianId(second)).orElseThrow().getLoginEmail())
				.isEqualTo("test@example.com");
	}

	@Test
	void 활성_상태가_아닌_보호자는_로그인할_수_없다() {
		String subject = UUID.randomUUID().toString();
		Long guardianId = jdbc.queryForObject("""
				INSERT INTO guardian (provider, subject, status, created_at, updated_at)
				VALUES ('GOOGLE', ?, 'INACTIVE', now(), now()) RETURNING id
				""", Long.class, subject);

		assertThatThrownBy(() -> loginWithFreshNonce(new VerifiedSocialUser(SocialProvider.GOOGLE, subject)))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS));
		assertThat(authSessionRepository.findAllByGuardianIdAndRevokedAtIsNull(guardianId)).isEmpty();
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void 신규_회원의_토큰_발급에_실패하면_보호자_등록과_Nonce_소비도_롤백된다() throws Exception {
		String subject = UUID.randomUUID().toString();
		String nonce = nonceService.issueNonce(SocialProvider.GOOGLE);
		when(accessTokenService.issueAccessToken(any(Long.class), any(UUID.class)))
				.thenThrow(new JwtEncodingException("Access Token 발급 실패"));

		try {
			assertThatThrownBy(() -> authSessionService.login(new VerifiedSocialLogin(
					new VerifiedSocialUser(SocialProvider.GOOGLE, subject), nonce, null)))
					.isInstanceOf(JwtEncodingException.class);

			assertThat(jdbc.queryForObject("SELECT count(*) FROM guardian WHERE provider = 'GOOGLE' AND subject = ?",
					Long.class, subject)).isZero();
			ArgumentCaptor<UUID> sessionId = ArgumentCaptor.forClass(UUID.class);
			verify(accessTokenService).issueAccessToken(any(Long.class), sessionId.capture());
			assertThat(authSessionRepository.findById(sessionId.getValue())).isEmpty();
			assertThat(refreshTokenRepository.findAllBySessionIdAndStatus(sessionId.getValue(), RefreshTokenStatus.ACTIVE))
					.isEmpty();
			nonceService.validateIssuedNonce(SocialProvider.GOOGLE, nonce);
		} finally {
			deleteNonce(nonce);
		}
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void Apple_로그인의_자체_토큰_발급에_실패하면_외부_RT_저장도_함께_롤백된다() throws Exception {
		String subject = UUID.randomUUID().toString();
		String nonce = nonceService.issueNonce(SocialProvider.APPLE);
		VerifiedSocialLogin login = new VerifiedSocialLogin(
				new VerifiedSocialUser(SocialProvider.APPLE, subject), nonce, "test-apple-refresh-token");
		when(accessTokenService.issueAccessToken(any(Long.class), any(UUID.class)))
				.thenThrow(new JwtEncodingException("Access Token 발급 실패"));

		try {
			assertThatThrownBy(() -> authSessionService.login(login)).isInstanceOf(JwtEncodingException.class);

			ArgumentCaptor<Long> guardianId = ArgumentCaptor.forClass(Long.class);
			ArgumentCaptor<UUID> sessionId = ArgumentCaptor.forClass(UUID.class);
			verify(accessTokenService).issueAccessToken(guardianId.capture(), sessionId.capture());
			assertThat(guardianRepository.findById(guardianId.getValue())).isEmpty();
			assertThat(socialCredentialRepository.findByGuardianIdAndProvider(guardianId.getValue(), SocialProvider.APPLE))
					.isEmpty();
			assertThat(authSessionRepository.findById(sessionId.getValue())).isEmpty();
			assertThat(refreshTokenRepository.findAllBySessionIdAndStatus(sessionId.getValue(), RefreshTokenStatus.ACTIVE))
					.isEmpty();
			nonceService.validateIssuedNonce(SocialProvider.APPLE, nonce);
		} finally {
			deleteNonce(nonce);
		}
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void 동일한_소셜_계정으로_동시에_로그인하면_보호자는_한_명만_등록된다() throws Exception {
		String subject = UUID.randomUUID().toString();
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.GOOGLE, subject);
		String firstNonce = nonceService.issueNonce(SocialProvider.GOOGLE);
		String secondNonce = nonceService.issueNonce(SocialProvider.GOOGLE);
		when(accessTokenService.issueAccessToken(any(Long.class), any(UUID.class)))
				.thenReturn("test-access-token");
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);

		try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
			Future<SocialLoginResult> first = executor.submit(() -> loginConcurrently(user, firstNonce, ready, start));
			Future<SocialLoginResult> second = executor.submit(() -> loginConcurrently(user, secondNonce, ready, start));
			assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
			start.countDown();
			SocialLoginResult firstResult = first.get(10, TimeUnit.SECONDS);
			SocialLoginResult secondResult = second.get(10, TimeUnit.SECONDS);

			assertThat(firstResult.isNewUser()).isNotEqualTo(secondResult.isNewUser());
			assertThat(findGuardianId(firstResult)).isEqualTo(findGuardianId(secondResult));
			assertThat(firstResult.refreshToken()).isNotEqualTo(secondResult.refreshToken());
			assertThat(jdbc.queryForObject("SELECT count(*) FROM guardian WHERE provider = 'GOOGLE' AND subject = ?",
					Long.class, subject)).isEqualTo(1L);
		} finally {
			deleteNonce(firstNonce);
			deleteNonce(secondNonce);
			jdbc.update("""
					DELETE FROM refresh_token WHERE session_id IN (
					    SELECT s.id FROM auth_session s JOIN guardian g ON g.id = s.guardian_id
					    WHERE g.provider = 'GOOGLE' AND g.subject = ?
					)
					""", subject);
			jdbc.update("""
					DELETE FROM auth_session WHERE guardian_id IN (
					    SELECT id FROM guardian WHERE provider = 'GOOGLE' AND subject = ?
					)
					""", subject);
			jdbc.update("DELETE FROM guardian WHERE provider = 'GOOGLE' AND subject = ?", subject);
		}
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void 동일한_Nonce로_동시에_로그인하면_한_요청만_세션과_토큰을_발급받는다() throws Exception {
		String subject = UUID.randomUUID().toString();
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.GOOGLE, subject);
		String nonce = nonceService.issueNonce(SocialProvider.GOOGLE);
		when(accessTokenService.issueAccessToken(any(Long.class), any(UUID.class)))
				.thenReturn("test-access-token");
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);

		try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
			Future<Boolean> first = executor.submit(() -> tryLoginConcurrently(user, nonce, ready, start));
			Future<Boolean> second = executor.submit(() -> tryLoginConcurrently(user, nonce, ready, start));
			assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
			start.countDown();

			assertThat(List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
					.containsExactlyInAnyOrder(true, false);
			verify(accessTokenService, times(1)).issueAccessToken(any(Long.class), any(UUID.class));
			assertThat(jdbc.queryForObject("""
					SELECT count(*) FROM auth_session s JOIN guardian g ON g.id = s.guardian_id
					WHERE g.provider = 'GOOGLE' AND g.subject = ?
					""", Long.class, subject)).isEqualTo(1L);
			assertThatThrownBy(() -> nonceService.validateIssuedNonce(SocialProvider.GOOGLE, nonce))
					.isInstanceOfSatisfying(BusinessException.class,
							exception -> assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS));
		} finally {
			deleteNonce(nonce);
			jdbc.update("DELETE FROM guardian WHERE provider = 'GOOGLE' AND subject = ?", subject);
		}
	}

	@Test
	void 동일한_보호자가_여러_번_로그인하면_서로_독립적인_활성_세션을_생성한다() {
		Long guardianId = insertGuardian();
		when(accessTokenService.issueAccessToken(eq(guardianId), any(UUID.class))).thenReturn("test-access-token");

		TokenPair first = authSessionService.createSession(guardianId);
		TokenPair second = authSessionService.createSession(guardianId);
		entityManager.flush();
		entityManager.clear();

		RefreshToken firstToken = refreshTokenRepository
				.findByTokenHash(refreshTokenService.hashRefreshToken(first.refreshToken()))
				.orElseThrow();
		RefreshToken secondToken = refreshTokenRepository
				.findByTokenHash(refreshTokenService.hashRefreshToken(second.refreshToken()))
				.orElseThrow();
		AuthSession firstSession = authSessionRepository.findById(firstToken.getSessionId()).orElseThrow();
		AuthSession secondSession = authSessionRepository.findById(secondToken.getSessionId()).orElseThrow();

		assertThat(first.refreshToken()).isNotEqualTo(second.refreshToken());
		assertThat(firstSession.getId()).isNotEqualTo(secondSession.getId());
		assertThat(authSessionRepository.findAllByGuardianIdAndRevokedAtIsNull(guardianId))
				.extracting(AuthSession::getId)
				.containsExactlyInAnyOrder(firstSession.getId(), secondSession.getId());
		assertThat(firstToken.getStatus()).isEqualTo(RefreshTokenStatus.ACTIVE);
		assertThat(secondToken.getStatus()).isEqualTo(RefreshTokenStatus.ACTIVE);
		assertThat(firstSession.getExpiresAt()).isEqualTo(firstToken.getExpiresAt());
		assertThat(secondSession.getExpiresAt()).isEqualTo(secondToken.getExpiresAt());
		verify(accessTokenService).issueAccessToken(guardianId, firstSession.getId());
		verify(accessTokenService).issueAccessToken(guardianId, secondSession.getId());
	}

	@Test
	void 현재_기기에서_로그아웃하면_같은_보호자의_다른_기기는_로그인_상태를_유지한다() {
		Long guardianId = insertGuardian();
		when(accessTokenService.issueAccessToken(eq(guardianId), any(UUID.class))).thenReturn("test-access-token");
		TokenPair first = authSessionService.createSession(guardianId);
		TokenPair second = authSessionService.createSession(guardianId);
		UUID firstSessionId = refreshTokenRepository
				.findSessionIdByTokenHash(refreshTokenService.hashRefreshToken(first.refreshToken())).orElseThrow();
		UUID secondSessionId = refreshTokenRepository
				.findSessionIdByTokenHash(refreshTokenService.hashRefreshToken(second.refreshToken())).orElseThrow();
		entityManager.clear();

		authSessionService.logout(first.refreshToken());
		entityManager.flush();
		entityManager.clear();

		assertThat(authSessionService.isActiveSession(firstSessionId, guardianId)).isFalse();
		assertThat(authSessionService.isActiveSession(secondSessionId, guardianId)).isTrue();
		assertThat(authSessionRepository.findById(firstSessionId).orElseThrow().getRevokeReason())
				.isEqualTo("LOGOUT");
		assertThat(refreshTokenRepository.findByTokenHash(refreshTokenService.hashRefreshToken(first.refreshToken()))
				.orElseThrow().getStatus()).isEqualTo(RefreshTokenStatus.REVOKED);
		assertThat(refreshTokenRepository.findByTokenHash(refreshTokenService.hashRefreshToken(second.refreshToken()))
				.orElseThrow().getStatus()).isEqualTo(RefreshTokenStatus.ACTIVE);
	}

	@Test
	void 이미_로그아웃한_RT로_다시_요청해도_기존_폐기_이력을_유지한다() {
		Long guardianId = insertGuardian();
		when(accessTokenService.issueAccessToken(eq(guardianId), any(UUID.class))).thenReturn("test-access-token");
		TokenPair tokens = authSessionService.createSession(guardianId);
		UUID sessionId = findToken(tokens.refreshToken()).getSessionId();
		entityManager.clear();

		authSessionService.logout(tokens.refreshToken());
		entityManager.flush();
		entityManager.clear();
		Instant revokedAt = authSessionRepository.findById(sessionId).orElseThrow().getRevokedAt();
		entityManager.clear();

		authSessionService.logout(tokens.refreshToken());
		entityManager.flush();
		entityManager.clear();

		AuthSession session = authSessionRepository.findById(sessionId).orElseThrow();
		assertThat(session.getRevokedAt()).isEqualTo(revokedAt);
		assertThat(session.getRevokeReason()).isEqualTo("LOGOUT");
		assertThat(authSessionService.isActiveSession(sessionId, guardianId)).isFalse();
		assertThat(findToken(tokens.refreshToken()).getStatus()).isEqualTo(RefreshTokenStatus.REVOKED);
	}

	@Test
	void 전체_세션_무효화는_대상_보호자의_세션만_폐기하고_기존_폐기_이력을_유지한다() {
		Long guardianId = insertGuardian();
		Long otherGuardianId = insertGuardian();
		when(accessTokenService.issueAccessToken(any(Long.class), any(UUID.class))).thenReturn("test-access-token");
		TokenPair first = authSessionService.createSession(guardianId);
		TokenPair second = authSessionService.createSession(guardianId);
		TokenPair previouslyLoggedOut = authSessionService.createSession(guardianId);
		TokenPair other = authSessionService.createSession(otherGuardianId);
		UUID firstSessionId = findToken(first.refreshToken()).getSessionId();
		UUID secondSessionId = findToken(second.refreshToken()).getSessionId();
		UUID previousSessionId = findToken(previouslyLoggedOut.refreshToken()).getSessionId();
		UUID otherSessionId = findToken(other.refreshToken()).getSessionId();
		entityManager.clear();
		authSessionService.logout(previouslyLoggedOut.refreshToken());
		entityManager.flush();
		entityManager.clear();
		Instant previousRevokedAt = authSessionRepository.findById(previousSessionId).orElseThrow().getRevokedAt();
		entityManager.clear();

		authSessionService.revokeAllSessions(guardianId);
		entityManager.flush();
		entityManager.clear();
		Instant firstRevokedAt = authSessionRepository.findById(firstSessionId).orElseThrow().getRevokedAt();
		entityManager.clear();

		authSessionService.revokeAllSessions(guardianId);
		entityManager.flush();
		entityManager.clear();

		assertThat(authSessionService.isActiveSession(firstSessionId, guardianId)).isFalse();
		assertThat(authSessionService.isActiveSession(secondSessionId, guardianId)).isFalse();
		assertThat(authSessionService.isActiveSession(otherSessionId, otherGuardianId)).isTrue();
		assertThat(authSessionRepository.findAllByGuardianIdAndRevokedAtIsNull(guardianId)).isEmpty();
		assertThat(authSessionRepository.findById(firstSessionId).orElseThrow().getRevokedAt()).isEqualTo(firstRevokedAt);
		assertThat(authSessionRepository.findById(secondSessionId).orElseThrow().getRevokedAt()).isEqualTo(firstRevokedAt);
		assertThat(authSessionRepository.findById(firstSessionId).orElseThrow().getRevokeReason())
				.isEqualTo("ALL_SESSIONS_REVOKED");
		AuthSession previousSession = authSessionRepository.findById(previousSessionId).orElseThrow();
		assertThat(previousSession.getRevokedAt()).isEqualTo(previousRevokedAt);
		assertThat(previousSession.getRevokeReason()).isEqualTo("LOGOUT");
		assertThat(refreshTokenRepository.findAllBySessionIdInAndStatus(
				List.of(firstSessionId, secondSessionId, previousSessionId), RefreshTokenStatus.ACTIVE)).isEmpty();
		assertThat(findToken(first.refreshToken()).getStatus()).isEqualTo(RefreshTokenStatus.REVOKED);
		assertThat(findToken(second.refreshToken()).getStatus()).isEqualTo(RefreshTokenStatus.REVOKED);
		assertThat(findToken(other.refreshToken()).getStatus()).isEqualTo(RefreshTokenStatus.ACTIVE);
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void Access_Token_발급에_실패하면_세션과_Refresh_Token은_함께_롤백된다() {
		UUID sessionId = new TransactionTemplate(transactionManager).execute(status -> {
			try {
				Long guardianId = insertGuardian();
				when(accessTokenService.issueAccessToken(eq(guardianId), any(UUID.class)))
						.thenThrow(new JwtEncodingException("Access Token 발급 실패"));

				assertThatThrownBy(() -> authSessionService.createSession(guardianId))
						.isInstanceOf(JwtEncodingException.class);
				assertThat(status.isRollbackOnly()).isTrue();

				ArgumentCaptor<UUID> sessionIdCaptor = ArgumentCaptor.forClass(UUID.class);
				verify(accessTokenService).issueAccessToken(eq(guardianId), sessionIdCaptor.capture());
				return sessionIdCaptor.getValue();
			} finally {
				status.setRollbackOnly();
			}
		});

		assertThat(authSessionRepository.findById(sessionId)).isEmpty();
		assertThat(refreshTokenRepository.findAllBySessionIdAndStatus(sessionId, RefreshTokenStatus.ACTIVE)).isEmpty();
	}

	private Long insertGuardian() {
		return jdbc.queryForObject("""
				INSERT INTO guardian (provider, subject, status, created_at, updated_at)
				VALUES ('GOOGLE', ?, 'ACTIVE', now(), now()) RETURNING id
				""", Long.class, UUID.randomUUID().toString());
	}

	private RefreshToken findToken(String refreshToken) {
		return refreshTokenRepository.findByTokenHash(refreshTokenService.hashRefreshToken(refreshToken)).orElseThrow();
	}

	private Long findGuardianId(SocialLoginResult result) {
		return authSessionRepository.findById(findToken(result.refreshToken()).getSessionId()).orElseThrow().getGuardianId();
	}

	private SocialLoginResult loginWithFreshNonce(VerifiedSocialUser user) {
		String providerRefreshToken = user.provider() == SocialProvider.APPLE ? "test-apple-refresh-token" : null;
		return loginWithFreshNonce(user, providerRefreshToken);
	}

	private SocialLoginResult loginWithFreshNonce(VerifiedSocialUser user, String providerRefreshToken) {
		return authSessionService.login(new VerifiedSocialLogin(user, nonceService.issueNonce(user.provider()), providerRefreshToken));
	}

	private void deleteNonce(String nonce) throws Exception {
		byte[] hash = MessageDigest.getInstance("SHA-256").digest(nonce.getBytes(StandardCharsets.UTF_8));
		jdbc.update("DELETE FROM auth_nonce WHERE nonce_hash = ?", HexFormat.of().formatHex(hash));
	}

	private SocialLoginResult loginConcurrently(VerifiedSocialUser user, String nonce, CountDownLatch ready, CountDownLatch start)
			throws InterruptedException {
		ready.countDown();
		if (!start.await(10, TimeUnit.SECONDS)) {
			throw new IllegalStateException("동시 로그인 테스트 시작 대기 시간 초과");
		}
		return authSessionService.login(new VerifiedSocialLogin(user, nonce, null));
	}

	private boolean tryLoginConcurrently(VerifiedSocialUser user, String nonce, CountDownLatch ready, CountDownLatch start)
			throws InterruptedException {
		try {
			loginConcurrently(user, nonce, ready, start);
			return true;
		} catch (BusinessException exception) {
			assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS);
			return false;
		}
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class AppleCipherTestConfig {

		@Bean
		AppleRefreshTokenCipher appleRefreshTokenCipher() {
			return new AppleRefreshTokenCipher(Base64.getEncoder().encodeToString(new byte[32]));
		}
	}
}
