package org.sopt.aepisode.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class RefreshTokenServiceTest {

	private static final String TEST_TOKEN = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";
	private static final long EXPIRATION_SECONDS = 2592000;

	private final RefreshTokenService refreshTokenService = new RefreshTokenService(EXPIRATION_SECONDS);
	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
			.withUserConfiguration(RefreshTokenService.class);

	@Test
	void Refresh_Token의_만료_기간이_30일이면_발급_시각으로부터_30일_후를_반환한다() {
		Instant issuedAt = Instant.parse("2026-12-29T00:00:00Z");

		assertThat(refreshTokenService.calculateExpiresAt(issuedAt)).isEqualTo(issuedAt.plus(30, ChronoUnit.DAYS));
	}

	@Test
	void 만료_기간_설정이_변경되면_Refresh_Token의_만료_시각에_반영된다() {
		Instant issuedAt = Instant.parse("2026-12-29T00:00:00Z");

		contextRunner.withPropertyValues("auth.refresh-token-expiration-seconds=86400")
				.run(context -> {
					assertThat(context).hasNotFailed();
					assertThat(context.getBean(RefreshTokenService.class).calculateExpiresAt(issuedAt))
							.isEqualTo(issuedAt.plus(1, ChronoUnit.DAYS));
				});
	}

	@ParameterizedTest
	@ValueSource(longs = {0, -1})
	void Refresh_Token의_만료_기간이_양수가_아니면_컨텍스트_시작에_실패한다(long expirationSeconds) {
		contextRunner.withPropertyValues("auth.refresh-token-expiration-seconds=" + expirationSeconds)
				.run(context -> {
					assertThat(context).hasFailed();
					assertThat(context.getStartupFailure())
							.hasRootCauseMessage("Refresh Token 만료 기간은 0초보다 길어야 합니다.");
				});
	}

	@Test
	void Refresh_Token의_발급_시각이_없으면_만료_시각을_계산할_수_없다() {
		assertThatThrownBy(() -> refreshTokenService.calculateExpiresAt(null))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void Refresh_Token을_생성하면_32바이트의_난수가_Base64_URL_문자열로_반환된다() {
		String token = refreshTokenService.generateRefreshToken();

		assertThat(token).hasSize(43).matches("[A-Za-z0-9_-]+");
		assertThat(Base64.getUrlDecoder().decode(token)).hasSize(32);
		assertThat(refreshTokenService.hashRefreshToken(token)).matches("[0-9a-f]{64}");
	}

	@Test
	void Refresh_Token을_반복해서_생성하면_서로_다른_토큰이_반환된다() {
		List<String> tokens = IntStream.range(0, 100)
				.mapToObj(index -> refreshTokenService.generateRefreshToken())
				.toList();

		assertThat(tokens).doesNotHaveDuplicates();
	}

	@Test
	void 동일한_Refresh_Token을_해싱하면_동일한_SHA256_해시가_반환된다() {
		String firstHash = refreshTokenService.hashRefreshToken(TEST_TOKEN);
		String secondHash = refreshTokenService.hashRefreshToken(TEST_TOKEN);

		assertThat(firstHash)
				.isEqualTo("0f007385b6f9d4b7eeb2748605afe1a984a0a3bfa3f014d09e2a784ce9e5cd1a")
				.isEqualTo(secondHash);
	}

	@Test
	void 서로_다른_Refresh_Token을_해싱하면_서로_다른_해시가_반환된다() {
		String otherToken = "B" + TEST_TOKEN.substring(1);

		assertThat(refreshTokenService.hashRefreshToken(TEST_TOKEN))
				.isNotEqualTo(refreshTokenService.hashRefreshToken(otherToken));
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {" ", "invalid-token", "header.payload.signature"})
	void Refresh_Token이_없거나_길이가_잘못되면_인증_실패_예외가_발생한다(String token) {
		assertInvalidRefreshToken(token);
	}

	@ParameterizedTest
	@ValueSource(strings = {"+", "/", ".", " ", "\n"})
	void Base64_URL에서_허용하지_않는_문자가_포함되면_인증_실패_예외가_발생한다(String invalidCharacter) {
		assertInvalidRefreshToken(invalidCharacter + TEST_TOKEN.substring(1));
	}

	@Test
	void 패딩이_포함된_Refresh_Token은_인증_실패_예외가_발생한다() {
		assertInvalidRefreshToken(TEST_TOKEN + "=");
	}

	@Test
	void 정규_Base64_URL_인코딩이_아닌_Refresh_Token은_인증_실패_예외가_발생한다() {
		assertInvalidRefreshToken(TEST_TOKEN.substring(0, 42) + "B");
	}

	private void assertInvalidRefreshToken(String token) {
		assertThatThrownBy(() -> refreshTokenService.hashRefreshToken(token))
				.isInstanceOfSatisfying(BusinessException.class, exception ->
						assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_REFRESH_TOKEN)
				);
	}
}
