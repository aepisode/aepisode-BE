package org.sopt.aepisode.auth.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.sopt.aepisode.auth.domain.AuthSession;
import org.sopt.aepisode.auth.domain.RefreshToken;
import org.sopt.aepisode.auth.domain.RefreshTokenStatus;
import org.sopt.aepisode.auth.dto.TokenPair;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.auth.exception.RefreshTokenReuseException;
import org.sopt.aepisode.auth.repository.AuthSessionRepository;
import org.sopt.aepisode.auth.repository.RefreshTokenRepository;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TokenReissueService {

	private static final String REUSE_DETECTED_REASON = "REUSE_DETECTED";

	private final AuthSessionRepository authSessionRepository;
	private final RefreshTokenRepository refreshTokenRepository;
	private final AccessTokenService accessTokenService;
	private final RefreshTokenService refreshTokenService;
	private final long retryWindowSeconds;

	public TokenReissueService(
			AuthSessionRepository authSessionRepository,
			RefreshTokenRepository refreshTokenRepository,
			AccessTokenService accessTokenService,
			RefreshTokenService refreshTokenService,
			@Value("${auth.refresh-token-retry-window-seconds}") long retryWindowSeconds
	) {
		if (retryWindowSeconds <= 0) {
			throw new IllegalArgumentException("Refresh Token 재시도 허용 시간은 0초보다 길어야 합니다.");
		}
		this.authSessionRepository = authSessionRepository;
		this.refreshTokenRepository = refreshTokenRepository;
		this.accessTokenService = accessTokenService;
		this.refreshTokenService = refreshTokenService;
		this.retryWindowSeconds = retryWindowSeconds;
	}

	// 재사용 탐지로 폐기한 세션과 토큰은 401을 반환하더라도 DB에 반영되어야 한다.
	@Transactional(noRollbackFor = RefreshTokenReuseException.class)
	public TokenPair reissue(String refreshToken, UUID requestId) {
		if (requestId == null) {
			throw new IllegalArgumentException("재발급 요청 식별자가 필요합니다.");
		}

		String tokenHash = refreshTokenService.hashRefreshToken(refreshToken);
		// 세션 잠금 전에 토큰 엔티티를 읽으면 잠금 대기 중 변경된 상태를 영속성 컨텍스트에서 놓칠 수 있다.
		UUID sessionId = refreshTokenRepository.findSessionIdByTokenHash(tokenHash)
				.orElseThrow(() -> new BusinessException(AuthErrorCode.INVALID_REFRESH_TOKEN));
		// 재발급과 세션 폐기는 동일한 세션 행을 먼저 잠가야 폐기와 토큰 교체가 엇갈리지 않는다.
		AuthSession session = authSessionRepository.findByIdForUpdate(sessionId)
				.orElseThrow(() -> new BusinessException(AuthErrorCode.INVALID_REFRESH_TOKEN));
		RefreshToken currentToken = refreshTokenRepository.findByTokenHash(tokenHash)
				.orElseThrow(() -> new BusinessException(AuthErrorCode.INVALID_REFRESH_TOKEN));

		Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
		if (!session.isActive(now)) {
			throw new BusinessException(AuthErrorCode.INVALID_REFRESH_TOKEN);
		}
		if (currentToken.getStatus() != RefreshTokenStatus.ACTIVE) {
			return recoverOrRevoke(session, currentToken, requestId, now);
		}
		if (!currentToken.isActive(now)
				|| refreshTokenRepository.existsBySessionIdAndRotationRequestId(sessionId, requestId)) {
			throw new BusinessException(AuthErrorCode.INVALID_REFRESH_TOKEN);
		}

		Instant expiresAt = refreshTokenService.calculateExpiresAt(now);
		currentToken.markUsed(now, requestId);
		session.renewExpiration(now, expiresAt);
		return issueReplacement(session, currentToken, now, expiresAt);
	}

	private TokenPair recoverOrRevoke(AuthSession session, RefreshToken usedToken, UUID requestId, Instant now) {
		UUID sessionId = usedToken.getSessionId();
		if (usedToken.matchesRotationRetry(requestId, now, retryWindowSeconds)) {
			Optional<RefreshToken> successor = refreshTokenRepository.findById(usedToken.getReplacedById())
					.filter(token -> token.getSessionId().equals(sessionId) && token.isActive(now));
			if (successor.isPresent()) {
				RefreshToken activeToken = successor.get();
				activeToken.revoke();
				// 동일 요청의 복구에서는 최초 사용 이력과 이미 연장된 세션 및 RT 만료 시각을 유지한다.
				return issueReplacement(session, usedToken, now, activeToken.getExpiresAt());
			}
		}

		usedToken.markReuseDetected(now);
		session.revoke(now, REUSE_DETECTED_REASON);
		refreshTokenRepository.findAllBySessionIdAndStatus(sessionId, RefreshTokenStatus.ACTIVE)
				.forEach(RefreshToken::revoke);
		throw new RefreshTokenReuseException();
	}

	private TokenPair issueReplacement(AuthSession session, RefreshToken usedToken, Instant now, Instant expiresAt) {
		UUID sessionId = usedToken.getSessionId();
		String newRefreshToken = refreshTokenService.generateRefreshToken();
		String newTokenHash = refreshTokenService.hashRefreshToken(newRefreshToken);

		// 세션당 ACTIVE 토큰은 하나만 저장할 수 있으므로 기존 토큰의 UPDATE를 새 토큰의 INSERT보다 먼저 반영한다.
		refreshTokenRepository.flush();
		RefreshToken replacement = refreshTokenRepository.saveAndFlush(
				new RefreshToken(sessionId, newTokenHash, now, expiresAt)
		);
		usedToken.linkReplacement(replacement.getId());

		String accessToken = accessTokenService.issueAccessToken(session.getGuardianId(), sessionId);
		return new TokenPair(accessToken, newRefreshToken);
	}
}
