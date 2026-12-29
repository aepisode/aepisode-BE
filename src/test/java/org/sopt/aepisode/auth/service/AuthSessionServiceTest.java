package org.sopt.aepisode.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.sopt.aepisode.auth.domain.AuthSession;
import org.sopt.aepisode.auth.domain.RefreshToken;
import org.sopt.aepisode.auth.domain.RefreshTokenStatus;
import org.sopt.aepisode.auth.dto.TokenPair;
import org.sopt.aepisode.auth.repository.AuthSessionRepository;
import org.sopt.aepisode.auth.repository.RefreshTokenRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AuthSessionServiceTest {

	private static final Long GUARDIAN_ID = 1L;
	private static final UUID SESSION_ID = UUID.randomUUID();
	private static final long EXPIRATION_SECONDS = 2592000;
	private static final String ACCESS_TOKEN = "test-access-token";

	@Mock
	private AuthSessionRepository authSessionRepository;

	@Mock
	private RefreshTokenRepository refreshTokenRepository;

	@Mock
	private AccessTokenService accessTokenService;

	private final RefreshTokenService refreshTokenService = new RefreshTokenService(EXPIRATION_SECONDS);

	private AuthSessionService authSessionService;

	@BeforeEach
	void setUp() {
		authSessionService = new AuthSessionService(
				authSessionRepository, refreshTokenRepository, accessTokenService, refreshTokenService
		);
	}

	@Test
	void 로그인_세션을_생성하면_Refresh_Token의_해시를_저장하고_토큰을_발급한다() {
		stubSessionSave();
		when(accessTokenService.issueAccessToken(GUARDIAN_ID, SESSION_ID)).thenReturn(ACCESS_TOKEN);
		Instant before = Instant.now().truncatedTo(ChronoUnit.SECONDS);

		TokenPair tokens = authSessionService.createSession(GUARDIAN_ID);

		Instant after = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		ArgumentCaptor<AuthSession> sessionCaptor = ArgumentCaptor.forClass(AuthSession.class);
		ArgumentCaptor<RefreshToken> tokenCaptor = ArgumentCaptor.forClass(RefreshToken.class);
		InOrder order = inOrder(authSessionRepository, refreshTokenRepository, accessTokenService);
		order.verify(authSessionRepository).saveAndFlush(sessionCaptor.capture());
		order.verify(refreshTokenRepository).saveAndFlush(tokenCaptor.capture());
		order.verify(accessTokenService).issueAccessToken(GUARDIAN_ID, SESSION_ID);
		AuthSession session = sessionCaptor.getValue();
		RefreshToken savedToken = tokenCaptor.getValue();

		assertThat(tokens.accessToken()).isEqualTo(ACCESS_TOKEN);
		assertThat(session.getGuardianId()).isEqualTo(GUARDIAN_ID);
		assertThat(savedToken.getSessionId()).isEqualTo(SESSION_ID);
		assertThat(savedToken.getTokenHash())
				.isEqualTo(refreshTokenService.hashRefreshToken(tokens.refreshToken()))
				.isNotEqualTo(tokens.refreshToken());
		assertThat(savedToken.getStatus()).isEqualTo(RefreshTokenStatus.ACTIVE);
		assertThat(savedToken.getIssuedAt()).isBetween(before, after);
		assertThat(savedToken.getExpiresAt()).isEqualTo(savedToken.getIssuedAt().plusSeconds(EXPIRATION_SECONDS));
		assertThat(session.getExpiresAt()).isEqualTo(savedToken.getExpiresAt());
	}

	@Test
	void 보호자_식별자가_없으면_로그인_세션을_생성할_수_없다() {
		assertThatThrownBy(() -> authSessionService.createSession(null))
				.isInstanceOf(IllegalArgumentException.class);
		verifyNoInteractions(authSessionRepository, refreshTokenRepository, accessTokenService);
	}

	@Test
	void 세션을_저장할_수_없으면_토큰을_발급하지_않는다() {
		when(authSessionRepository.saveAndFlush(any(AuthSession.class)))
				.thenThrow(new DataIntegrityViolationException("세션 저장 실패"));

		assertThatThrownBy(() -> authSessionService.createSession(GUARDIAN_ID))
				.isInstanceOf(DataIntegrityViolationException.class);
		verifyNoInteractions(refreshTokenRepository, accessTokenService);
	}

	@Test
	void Refresh_Token_저장에_실패하면_Access_Token을_발급하지_않는다() {
		stubSessionSave();
		when(refreshTokenRepository.saveAndFlush(any(RefreshToken.class)))
				.thenThrow(new DataIntegrityViolationException("Refresh Token 저장 실패"));

		assertThatThrownBy(() -> authSessionService.createSession(GUARDIAN_ID))
				.isInstanceOf(DataIntegrityViolationException.class);
		verifyNoInteractions(accessTokenService);
	}

	@Test
	void 발급_결과를_문자열로_변환하면_토큰_원문을_노출하지_않는다() {
		TokenPair tokens = new TokenPair(ACCESS_TOKEN, "test-refresh-token");

		assertThat(tokens.toString()).doesNotContain(tokens.accessToken(), tokens.refreshToken());
	}

	private void stubSessionSave() {
		when(authSessionRepository.saveAndFlush(any(AuthSession.class))).thenAnswer(invocation -> {
			AuthSession session = invocation.getArgument(0);
			ReflectionTestUtils.setField(session, "id", SESSION_ID);
			return session;
		});
	}
}
