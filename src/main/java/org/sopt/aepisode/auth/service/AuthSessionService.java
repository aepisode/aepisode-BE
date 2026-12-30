package org.sopt.aepisode.auth.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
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
import org.sopt.aepisode.auth.infrastructure.apple.AppleTokenClient;
import org.sopt.aepisode.auth.repository.AuthSessionRepository;
import org.sopt.aepisode.auth.repository.RefreshTokenRepository;
import org.sopt.aepisode.auth.repository.SocialCredentialRepository;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.global.exception.CommonErrorCode;
import org.sopt.aepisode.guardian.dto.GuardianLoginResult;
import org.sopt.aepisode.guardian.service.GuardianService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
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
	private final NonceService nonceService;
	private final SocialCredentialRepository socialCredentialRepository;
	private final Optional<AppleRefreshTokenCipher> appleRefreshTokenCipher;
	private final Optional<AppleTokenClient> appleTokenClient;

	public VerifiedSocialLogin verifySocialLogin(
			SocialProvider provider, String identityToken, String authorizationCode, String nonce
	) {
		if (provider == null || identityToken == null || identityToken.isBlank()) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT);
		}
		if (provider == SocialProvider.APPLE && (authorizationCode == null || authorizationCode.isBlank()
				|| appleTokenClient.isEmpty() || appleRefreshTokenCipher.isEmpty())) {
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
		nonceService.validateIssuedNonce(provider, nonce);
		VerifiedSocialUser verifiedUser = verifiers.getFirst().verify(identityToken, nonce);
		if (verifiedUser == null || verifiedUser.provider() != provider) {
			throw new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
		}
		String providerRefreshToken = null;
		if (provider == SocialProvider.APPLE) {
			// Apple 외부 호출은 DB 트랜잭션을 시작하기 전에 완료한다.
			providerRefreshToken = appleTokenClient.orElseThrow()
					.exchangeAuthorizationCode(authorizationCode, verifiedUser, nonce);
			if (providerRefreshToken == null || providerRefreshToken.isBlank()) {
				throw new BusinessException(AuthErrorCode.SOCIAL_LOGIN_SERVER_ERROR);
			}
		}
		return new VerifiedSocialLogin(verifiedUser, nonce, providerRefreshToken);
	}

	@Transactional
	public SocialLoginResult login(VerifiedSocialLogin verifiedLogin) {
		if (verifiedLogin == null || verifiedLogin.user() == null) {
			throw new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
		}
		VerifiedSocialUser verifiedUser = verifiedLogin.user();
		String providerRefreshToken = verifiedLogin.providerRefreshToken();
		if (verifiedUser.provider() == SocialProvider.APPLE
				&& (providerRefreshToken == null || providerRefreshToken.isBlank())) {
			throw new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
		}
		// 토큰 검증 이후 소비하며, 회원 등록이나 세션 발급이 실패하면 소비도 함께 롤백한다.
		nonceService.consumeNonce(verifiedUser.provider(), verifiedLogin.nonce());
		GuardianLoginResult guardian = guardianService.findOrRegisterForLogin(
				verifiedUser.provider().name(), verifiedUser.subject(), verifiedUser.loginEmail()
		).orElseThrow(() -> new BusinessException(AuthErrorCode.INVALID_CREDENTIALS));
		// 보호자 행 잠금을 확보한 상태에서 외부 RT를 저장하고 자체 세션까지 같은 트랜잭션에서 발급한다.
		if (verifiedUser.provider() == SocialProvider.APPLE) {
			saveAppleRefreshToken(guardian.guardianId(), providerRefreshToken);
		}
		TokenPair tokens = createSession(guardian.guardianId());
		return new SocialLoginResult(tokens.accessToken(), tokens.refreshToken(), guardian.isNewUser());
	}

	@Transactional(propagation = Propagation.MANDATORY)
	void saveAppleRefreshToken(Long guardianId, String appleRefreshToken) {
		if (guardianId == null) {
			throw new IllegalArgumentException("보호자 식별자가 필요합니다.");
		}
		AppleRefreshTokenCipher cipher = appleRefreshTokenCipher
				.orElseThrow(() -> new IllegalStateException("Apple Refresh Token 암호화 설정이 필요합니다."));
		String encryptedToken = cipher.encrypt(appleRefreshToken);
		socialCredentialRepository.findByGuardianIdAndProvider(guardianId, SocialProvider.APPLE)
				.ifPresentOrElse(credential -> credential.replaceAppleRefreshToken(encryptedToken),
						() -> socialCredentialRepository.save(SocialCredential.activeApple(guardianId, encryptedToken)));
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
	public void logout(String refreshToken) {
		String tokenHash = refreshTokenService.hashRefreshToken(refreshToken);
		UUID sessionId = refreshTokenRepository.findSessionIdByTokenHash(tokenHash)
				.orElseThrow(() -> new BusinessException(AuthErrorCode.INVALID_REFRESH_TOKEN));
		AuthSession session = authSessionRepository.findForUpdateById(sessionId)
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
