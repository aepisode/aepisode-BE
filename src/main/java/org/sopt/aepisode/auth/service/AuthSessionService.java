package org.sopt.aepisode.auth.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.auth.domain.AuthSession;
import org.sopt.aepisode.auth.domain.RefreshToken;
import org.sopt.aepisode.auth.dto.TokenPair;
import org.sopt.aepisode.auth.repository.AuthSessionRepository;
import org.sopt.aepisode.auth.repository.RefreshTokenRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthSessionService {

	private final AuthSessionRepository authSessionRepository;
	private final RefreshTokenRepository refreshTokenRepository;
	private final AccessTokenService accessTokenService;
	private final RefreshTokenService refreshTokenService;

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
}
