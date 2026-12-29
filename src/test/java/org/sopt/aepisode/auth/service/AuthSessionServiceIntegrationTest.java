package org.sopt.aepisode.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.sopt.aepisode.auth.domain.AuthSession;
import org.sopt.aepisode.auth.domain.RefreshToken;
import org.sopt.aepisode.auth.domain.RefreshTokenStatus;
import org.sopt.aepisode.auth.dto.TokenPair;
import org.sopt.aepisode.auth.repository.AuthSessionRepository;
import org.sopt.aepisode.auth.repository.RefreshTokenRepository;
import org.sopt.aepisode.global.config.JpaAuditingConfig;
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
@Import({JpaAuditingConfig.class, AuthSessionService.class, RefreshTokenService.class})
@ActiveProfiles("test")
class AuthSessionServiceIntegrationTest {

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

		authSessionService.logout(guardianId, firstSessionId, first.refreshToken());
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
}
