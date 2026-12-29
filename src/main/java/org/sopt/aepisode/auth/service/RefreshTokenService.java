package org.sopt.aepisode.auth.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.stereotype.Service;

@Service
public class RefreshTokenService {

	private static final int TOKEN_BYTES = 32;
	private static final int ENCODED_TOKEN_LENGTH = 43;
	private static final Base64.Encoder TOKEN_ENCODER = Base64.getUrlEncoder().withoutPadding();
	private static final Base64.Decoder TOKEN_DECODER = Base64.getUrlDecoder();

	private final SecureRandom secureRandom = new SecureRandom();

	public String generateRefreshToken() {
		byte[] tokenBytes = new byte[TOKEN_BYTES];
		secureRandom.nextBytes(tokenBytes);
		return TOKEN_ENCODER.encodeToString(tokenBytes);
	}

	public String hashRefreshToken(String refreshToken) {
		validateTokenFormat(refreshToken);

		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			return HexFormat.of().formatHex(digest.digest(refreshToken.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 해시 알고리즘을 사용할 수 없습니다.", exception);
		}
	}

	private void validateTokenFormat(String refreshToken) {
		if (refreshToken == null || refreshToken.length() != ENCODED_TOKEN_LENGTH) {
			throw new BusinessException(AuthErrorCode.INVALID_REFRESH_TOKEN);
		}

		byte[] tokenBytes;
		try {
			tokenBytes = TOKEN_DECODER.decode(refreshToken);
		} catch (IllegalArgumentException exception) {
			throw new BusinessException(AuthErrorCode.INVALID_REFRESH_TOKEN);
		}

		// 같은 난수 바이트가 여러 토큰 문자열로 표현되지 않도록 정규 인코딩만 허용한다.
		if (tokenBytes.length != TOKEN_BYTES || !TOKEN_ENCODER.encodeToString(tokenBytes).equals(refreshToken)) {
			throw new BusinessException(AuthErrorCode.INVALID_REFRESH_TOKEN);
		}
	}
}
