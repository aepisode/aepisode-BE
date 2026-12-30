package org.sopt.aepisode.auth.service;

import java.security.SecureRandom;
import java.util.Base64;

final class SecureRandomString {

	private static final int RANDOM_BYTES = 32;
	private static final int ENCODED_LENGTH = 43;
	private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
	private static final Base64.Decoder DECODER = Base64.getUrlDecoder();
	private static final SecureRandom SECURE_RANDOM = new SecureRandom();

	private SecureRandomString() {
	}

	static String generate() {
		byte[] randomBytes = new byte[RANDOM_BYTES];
		SECURE_RANDOM.nextBytes(randomBytes);
		return ENCODER.encodeToString(randomBytes);
	}

	static boolean hasValidFormat(String value) {
		if (value == null || value.length() != ENCODED_LENGTH) {
			return false;
		}

		byte[] decoded;
		try {
			decoded = DECODER.decode(value);
		} catch (IllegalArgumentException exception) {
			return false;
		}

		// 같은 난수 바이트가 여러 문자열로 표현되지 않도록 정규 인코딩만 허용한다.
		return decoded.length == RANDOM_BYTES && ENCODER.encodeToString(decoded).equals(value);
	}
}
