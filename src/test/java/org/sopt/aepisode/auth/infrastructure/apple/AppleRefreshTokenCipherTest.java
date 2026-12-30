package org.sopt.aepisode.auth.infrastructure.apple;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class AppleRefreshTokenCipherTest {

	private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);
	private static final String REFRESH_TOKEN = "test-apple-refresh-token";

	private final AppleRefreshTokenCipher cipher = new AppleRefreshTokenCipher(KEY);

	@Test
	void Apple_Refresh_Token을_암호화하면_같은_키로_원본을_복원할_수_있다() {
		String encrypted = cipher.encrypt(REFRESH_TOKEN);

		assertThat(encrypted).doesNotContain(REFRESH_TOKEN).startsWith("v1:");
		assertThat(new AppleRefreshTokenCipher(KEY).decrypt(encrypted)).isEqualTo(REFRESH_TOKEN);
	}

	@Test
	void 같은_토큰을_여러_번_암호화해도_암호문은_서로_다르다() {
		String first = cipher.encrypt(REFRESH_TOKEN);
		String second = cipher.encrypt(REFRESH_TOKEN);

		assertThat(first).isNotEqualTo(second);
		assertThat(cipher.decrypt(first)).isEqualTo(REFRESH_TOKEN);
		assertThat(cipher.decrypt(second)).isEqualTo(REFRESH_TOKEN);
	}

	@Test
	void 다른_암호화_키로는_토큰을_복호화할_수_없다() {
		byte[] otherKey = new byte[32];
		otherKey[0] = 1;
		AppleRefreshTokenCipher otherCipher = new AppleRefreshTokenCipher(Base64.getEncoder().encodeToString(otherKey));

		assertThatThrownBy(() -> otherCipher.decrypt(cipher.encrypt(REFRESH_TOKEN)))
				.isInstanceOf(IllegalStateException.class)
				.hasNoCause();
	}

	@Test
	void 암호문이_변조되면_복호화할_수_없다() {
		String encrypted = cipher.encrypt(REFRESH_TOKEN);
		byte[] payload = Base64.getDecoder().decode(encrypted.substring("v1:".length()));
		payload[payload.length - 1] ^= 1;
		String tampered = "v1:" + Base64.getEncoder().encodeToString(payload);

		assertThatThrownBy(() -> cipher.decrypt(tampered))
				.isInstanceOf(IllegalStateException.class)
				.hasNoCause();
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {" ", "invalid-key"})
	void 암호화_키가_유효하지_않으면_암호화_객체를_생성할_수_없다(String key) {
		assertThatThrownBy(() -> new AppleRefreshTokenCipher(key))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("APPLE_REFRESH_TOKEN_ENCRYPTION_KEY")
				.hasNoCause();
	}

	@ParameterizedTest
	@ValueSource(ints = {16, 24, 31, 33})
	void 암호화_키가_32바이트가_아니면_암호화_객체를_생성할_수_없다(int length) {
		String key = Base64.getEncoder().encodeToString(new byte[length]);

		assertThatThrownBy(() -> new AppleRefreshTokenCipher(key))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("APPLE_REFRESH_TOKEN_ENCRYPTION_KEY");
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {" "})
	void Refresh_Token이_비어_있으면_암호화하지_않는다(String refreshToken) {
		assertThatThrownBy(() -> cipher.encrypt(refreshToken))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {"plain-token", "v2:AAAA"})
	void 암호문_버전_형식이_잘못되면_복호화하지_않는다(String encrypted) {
		assertThatThrownBy(() -> cipher.decrypt(encrypted))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@ParameterizedTest
	@ValueSource(strings = {"v1:", "v1:invalid!", "v1:AAAA"})
	void 암호문_내용이_손상되면_복호화하지_않는다(String encrypted) {
		assertThatThrownBy(() -> cipher.decrypt(encrypted))
				.isInstanceOf(IllegalStateException.class)
				.hasNoCause();
	}
}
