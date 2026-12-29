package org.sopt.aepisode.auth.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.auth.domain.AuthSession;
import org.sopt.aepisode.auth.domain.RefreshToken;
import org.sopt.aepisode.auth.dto.TokenPair;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.auth.repository.AuthSessionRepository;
import org.sopt.aepisode.auth.repository.RefreshTokenRepository;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TokenReissueService {

	private final AuthSessionRepository authSessionRepository;
	private final RefreshTokenRepository refreshTokenRepository;
	private final AccessTokenService accessTokenService;
	private final RefreshTokenService refreshTokenService;

	@Transactional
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
		if (!session.isActive(now) || !currentToken.isActive(now)
				|| refreshTokenRepository.existsBySessionIdAndRotationRequestId(sessionId, requestId)) {
			throw new BusinessException(AuthErrorCode.INVALID_REFRESH_TOKEN);
		}

		Instant expiresAt = refreshTokenService.calculateExpiresAt(now);
		String newRefreshToken = refreshTokenService.generateRefreshToken();
		String newTokenHash = refreshTokenService.hashRefreshToken(newRefreshToken);

		currentToken.markUsed(now, requestId);
		session.renewExpiration(now, expiresAt);
		// 세션당 ACTIVE 토큰은 하나만 저장할 수 있으므로 기존 토큰의 UPDATE를 새 토큰의 INSERT보다 먼저 반영한다.
		refreshTokenRepository.flush();
		RefreshToken replacement = refreshTokenRepository.saveAndFlush(
				new RefreshToken(sessionId, newTokenHash, now, expiresAt)
		);
		currentToken.linkReplacement(replacement.getId());

		String accessToken = accessTokenService.issueAccessToken(session.getGuardianId(), sessionId);
		return new TokenPair(accessToken, newRefreshToken);
	}
}
