package org.sopt.aepisode.auth.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.auth.domain.AuthSession;
import org.sopt.aepisode.auth.domain.RefreshToken;
import org.sopt.aepisode.auth.domain.RefreshTokenStatus;
import org.sopt.aepisode.auth.domain.SocialProvider;
import org.sopt.aepisode.auth.domain.VerifiedSocialUser;
import org.sopt.aepisode.auth.dto.SocialLoginResult;
import org.sopt.aepisode.auth.dto.TokenPair;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.auth.repository.AuthSessionRepository;
import org.sopt.aepisode.auth.repository.RefreshTokenRepository;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.global.exception.CommonErrorCode;
import org.sopt.aepisode.guardian.dto.GuardianLoginResult;
import org.sopt.aepisode.guardian.service.GuardianService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthSessionService {

	private static final String LOGOUT_REASON = "LOGOUT";
	private static final String ALL_SESSIONS_REVOKED_REASON = "ALL_SESSIONS_REVOKED";

	private final AuthSessionRepository authSessionRepository;
	private final RefreshTokenRepository refreshTokenRepository;
	private final AccessTokenService accessTokenService;
	private final RefreshTokenService refreshTokenService;
	private final GuardianService guardianService;
	private final List<SocialTokenVerifier> socialTokenVerifiers;

	public VerifiedSocialUser verifySocialToken(SocialProvider provider, String identityToken) {
		// Apple은 인가 코드 교환 및 외부 RT 저장이 연결되기 전에는 자체 세션을 발급하지 않는다.
		if (provider == null || provider == SocialProvider.APPLE || identityToken == null || identityToken.isBlank()) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT);
		}

		List<SocialTokenVerifier> verifiers = socialTokenVerifiers.stream()
				.filter(verifier -> verifier.provider() == provider)
				.toList();
		if (verifiers.isEmpty()) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT);
		}
		if (verifiers.size() > 1) {
			throw new IllegalStateException("동일한 소셜 로그인 제공자의 검증기가 중복 등록되었습니다.");
		}
		VerifiedSocialUser verifiedUser = verifiers.getFirst().verify(identityToken);
		if (verifiedUser == null || verifiedUser.provider() != provider) {
			throw new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
		}
		return verifiedUser;
	}

	@Transactional
	public SocialLoginResult login(VerifiedSocialUser verifiedUser) {
		if (verifiedUser == null) {
			throw new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
		}
		GuardianLoginResult guardian = guardianService.findOrRegisterForLogin(
				verifiedUser.provider().name(), verifiedUser.subject(), verifiedUser.loginEmail()
		).orElseThrow(() -> new BusinessException(AuthErrorCode.INVALID_CREDENTIALS));
		TokenPair tokens = createSession(guardian.guardianId());
		return new SocialLoginResult(tokens.accessToken(), tokens.refreshToken(), guardian.isNewUser());
	}

	@Transactional
	public TokenPair createSession(Long guardianId) {
		if (guardianId == null) {
			throw new IllegalArgumentException("보호자 식별자가 필요합니다.");
		}

		Instant issuedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		Instant expiresAt = refreshTokenService.calculateExpiresAt(issuedAt);
		String refreshToken = refreshTokenService.generateRefreshToken();
		String tokenHash = refreshTokenService.hashRefreshToken(refreshToken);

		AuthSession session = authSessionRepository.saveAndFlush(new AuthSession(guardianId, expiresAt));
		UUID sessionId = session.getId();
		refreshTokenRepository.saveAndFlush(new RefreshToken(sessionId, tokenHash, issuedAt, expiresAt));

		String accessToken = accessTokenService.issueAccessToken(guardianId, sessionId);
		return new TokenPair(accessToken, refreshToken);
	}

	@Transactional(readOnly = true)
	public boolean isActiveSession(UUID sessionId, Long guardianId) {
		return authSessionRepository.findByIdAndGuardianId(sessionId, guardianId)
				.map(session -> session.isActive(Instant.now()))
				.orElse(false);
	}

	@Transactional
	public void logout(Long guardianId, UUID sessionId, String refreshToken) {
		String tokenHash = refreshTokenService.hashRefreshToken(refreshToken);
		AuthSession session = authSessionRepository.findForUpdateById(sessionId)
				.filter(candidate -> candidate.getGuardianId().equals(guardianId))
				.orElseThrow(() -> new BusinessException(AuthErrorCode.INVALID_LOGIN));
		refreshTokenRepository.findSessionIdByTokenHash(tokenHash)
				.filter(sessionId::equals)
				.orElseThrow(() -> new BusinessException(AuthErrorCode.INVALID_REFRESH_TOKEN));

		session.revoke(Instant.now(), LOGOUT_REASON);
		refreshTokenRepository.findAllBySessionIdAndStatus(sessionId, RefreshTokenStatus.ACTIVE)
				.forEach(RefreshToken::revoke);
	}

	@Transactional
	public void revokeAllSessions(Long guardianId) {
		if (guardianId == null) {
			throw new IllegalArgumentException("보호자 식별자가 필요합니다.");
		}

		List<AuthSession> sessions = authSessionRepository
				.findAllForUpdateByGuardianIdAndRevokedAtIsNullOrderByIdAsc(guardianId);
		if (sessions.isEmpty()) {
			return;
		}

		List<UUID> sessionIds = sessions.stream().map(AuthSession::getId).toList();
		List<RefreshToken> activeTokens = refreshTokenRepository
				.findAllBySessionIdInAndStatus(sessionIds, RefreshTokenStatus.ACTIVE);
		Instant now = Instant.now();

		sessions.forEach(session -> session.revoke(now, ALL_SESSIONS_REVOKED_REASON));
		activeTokens.forEach(RefreshToken::revoke);
	}
}
