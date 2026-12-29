package org.sopt.aepisode.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.sopt.aepisode.auth.config.JwtConfig;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;

class AccessTokenServiceTest {

	private static final String ISSUER = "test-issuer";
	private static final String AUDIENCE = "test-audience";
	private static final long EXPIRATION_SECONDS = 1800;

	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
			.withPropertyValues(
					"jwt.secret=" + generateSecret(),
					"jwt.issuer=" + ISSUER,
					"jwt.audience=" + AUDIENCE,
					"jwt.access-token-expiration-seconds=" + EXPIRATION_SECONDS
			)
			.withUserConfiguration(JwtConfig.class, AccessTokenService.class);

	@Test
	void 사용자와_세션_식별자가_있으면_기존_검증_규격에_맞는_Access_Token을_발급한다() {
		contextRunner.run(context -> {
			assertThat(context).hasNotFailed();
			AccessTokenService accessTokenService = context.getBean(AccessTokenService.class);
			Instant before = Instant.now().truncatedTo(ChronoUnit.SECONDS);

			String token = accessTokenService.issueAccessToken(123L, "test-session");
			Jwt jwt = context.getBean(JwtDecoder.class).decode(token);
			Instant after = Instant.now().truncatedTo(ChronoUnit.SECONDS);

			assertThat(jwt.getClaimAsString("iss")).isEqualTo(ISSUER);
			assertThat(jwt.getAudience()).containsExactly(AUDIENCE);
			assertThat(jwt.getSubject()).isEqualTo("123");
			assertThat(jwt.getClaimAsString("sid")).isEqualTo("test-session");
			assertThat(jwt.getIssuedAt()).isBetween(before, after);
			assertThat(jwt.getExpiresAt()).isEqualTo(jwt.getIssuedAt().plusSeconds(EXPIRATION_SECONDS));
			assertThat(jwt.getHeaders().get("alg")).isEqualTo("HS256");
			assertThat(jwt.getHeaders().get("typ")).isEqualTo("at+jwt");
			assertThat(jwt.getClaims().keySet()).containsExactlyInAnyOrder("iss", "aud", "sub", "sid", "iat", "exp");
		});
	}

	@Test
	void 만료_기간_설정이_변경되면_발급되는_Access_Token에_반영된다() {
		contextRunner.withPropertyValues("jwt.access-token-expiration-seconds=600")
				.run(context -> {
					String token = context.getBean(AccessTokenService.class).issueAccessToken(123L, "test-session");
					Jwt jwt = context.getBean(JwtDecoder.class).decode(token);

					assertThat(jwt.getExpiresAt()).isEqualTo(jwt.getIssuedAt().plusSeconds(600));
				});
	}

	@Test
	void Long_범위의_사용자_식별자가_있으면_원본_값을_유지하여_Access_Token을_발급한다() {
		contextRunner.run(context -> {
			String token = context.getBean(AccessTokenService.class).issueAccessToken(Long.MAX_VALUE, "test-session");
			Jwt jwt = context.getBean(JwtDecoder.class).decode(token);

			assertThat(jwt.getSubject()).isEqualTo(Long.toString(Long.MAX_VALUE));
		});
	}

	@Test
	void 사용자_식별자가_없으면_Access_Token을_발급할_수_없다() {
		AccessTokenService service = new AccessTokenService(mock(JwtEncoder.class), ISSUER, AUDIENCE, EXPIRATION_SECONDS);

		assertThatThrownBy(() -> service.issueAccessToken(null, "test-session"))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {" ", "\t", "\n"})
	void 세션_식별자가_없으면_Access_Token을_발급할_수_없다(String sessionId) {
		AccessTokenService service = new AccessTokenService(mock(JwtEncoder.class), ISSUER, AUDIENCE, EXPIRATION_SECONDS);

		assertThatThrownBy(() -> service.issueAccessToken(123L, sessionId))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@ParameterizedTest
	@ValueSource(longs = {0, -1})
	void 만료_기간이_양수가_아니면_컨텍스트_시작에_실패한다(long expirationSeconds) {
		contextRunner.withPropertyValues("jwt.access-token-expiration-seconds=" + expirationSeconds)
				.run(context -> {
					assertThat(context).hasFailed();
					assertThat(context.getStartupFailure())
							.hasRootCauseMessage("Access Token 만료 기간은 0초보다 길어야 합니다.");
				});
	}

	private static String generateSecret() {
		byte[] key = new byte[32];
		new SecureRandom().nextBytes(key);
		return Base64.getEncoder().encodeToString(key);
	}
}
