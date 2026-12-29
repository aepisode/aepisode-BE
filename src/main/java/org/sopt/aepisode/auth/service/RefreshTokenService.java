package org.sopt.aepisode.auth.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class RefreshTokenService {

	private final long expirationSeconds;

	public RefreshTokenService(@Value("${auth.refresh-token-expiration-seconds}") long expirationSeconds) {
		if (expirationSeconds <= 0) {
			throw new IllegalArgumentException("Refresh Token 만료 기간은 0초보다 길어야 합니다.");
		}

		this.expirationSeconds = expirationSeconds;
	}

	public String generateRefreshToken() {
		return SecureRandomString.generate();
	}

	public Instant calculateExpiresAt(Instant issuedAt) {
		if (issuedAt == null) {
			throw new IllegalArgumentException("Refresh Token 발급 시각이 필요합니다.");
		}

		return issuedAt.plusSeconds(expirationSeconds);
	}

	public String hashRefreshToken(String refreshToken) {
		if (!SecureRandomString.hasValidFormat(refreshToken)) {
			throw new BusinessException(AuthErrorCode.INVALID_REFRESH_TOKEN);
		}

		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			return HexFormat.of().formatHex(digest.digest(refreshToken.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 해시 알고리즘을 사용할 수 없습니다.", exception);
		}
	}
}
