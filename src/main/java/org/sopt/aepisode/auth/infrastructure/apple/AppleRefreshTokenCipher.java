package org.sopt.aepisode.auth.infrastructure.apple;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public class AppleRefreshTokenCipher {

	private static final String TRANSFORMATION = "AES/GCM/NoPadding";
	private static final String FORMAT_PREFIX = "v1:";
	private static final int KEY_LENGTH_BYTES = 32;
	private static final int IV_LENGTH_BYTES = 12;
	private static final int TAG_LENGTH_BITS = 128;
	private static final String INVALID_KEY_MESSAGE =
			"APPLE_REFRESH_TOKEN_ENCRYPTION_KEY는 Base64로 인코딩된 32바이트 키여야 합니다.";

	private final SecretKey encryptionKey;
	private final SecureRandom secureRandom = new SecureRandom();

	public AppleRefreshTokenCipher(String encodedKey) {
		if (encodedKey == null || encodedKey.isBlank()) {
			throw new IllegalArgumentException(INVALID_KEY_MESSAGE);
		}
		byte[] keyBytes;
		try {
			keyBytes = Base64.getDecoder().decode(encodedKey);
		} catch (IllegalArgumentException exception) {
			throw new IllegalArgumentException(INVALID_KEY_MESSAGE);
		}
		if (keyBytes.length != KEY_LENGTH_BYTES) {
			throw new IllegalArgumentException(INVALID_KEY_MESSAGE);
		}
		this.encryptionKey = new SecretKeySpec(keyBytes, "AES");
	}

	public String encrypt(String refreshToken) {
		if (refreshToken == null || refreshToken.isBlank()) {
			throw new IllegalArgumentException("Apple Refresh Token이 필요합니다.");
		}
		// 같은 키로 암호화할 때마다 새로운 IV를 생성하고 복호화를 위해 암호문과 함께 저장한다.
		byte[] iv = new byte[IV_LENGTH_BYTES];
		secureRandom.nextBytes(iv);
		try {
			Cipher cipher = Cipher.getInstance(TRANSFORMATION);
			cipher.init(Cipher.ENCRYPT_MODE, encryptionKey, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
			byte[] encrypted = cipher.doFinal(refreshToken.getBytes(StandardCharsets.UTF_8));
			byte[] payload = ByteBuffer.allocate(iv.length + encrypted.length).put(iv).put(encrypted).array();
			return FORMAT_PREFIX + Base64.getEncoder().encodeToString(payload);
		} catch (GeneralSecurityException exception) {
			throw new IllegalStateException("Apple Refresh Token 암호화에 실패했습니다.");
		}
	}

	public String decrypt(String encryptedRefreshToken) {
		if (encryptedRefreshToken == null || !encryptedRefreshToken.startsWith(FORMAT_PREFIX)) {
			throw new IllegalArgumentException("Apple Refresh Token 암호문 형식이 올바르지 않습니다.");
		}
		try {
			byte[] payload = Base64.getDecoder().decode(encryptedRefreshToken.substring(FORMAT_PREFIX.length()));
			if (payload.length <= IV_LENGTH_BYTES + TAG_LENGTH_BITS / Byte.SIZE) {
				throw new IllegalArgumentException();
			}
			ByteBuffer buffer = ByteBuffer.wrap(payload);
			byte[] iv = new byte[IV_LENGTH_BYTES];
			buffer.get(iv);
			byte[] encrypted = new byte[buffer.remaining()];
			buffer.get(encrypted);
			Cipher cipher = Cipher.getInstance(TRANSFORMATION);
			cipher.init(Cipher.DECRYPT_MODE, encryptionKey, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
			return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
		} catch (GeneralSecurityException | IllegalArgumentException exception) {
			throw new IllegalStateException("Apple Refresh Token 복호화에 실패했습니다.");
		}
	}
}
