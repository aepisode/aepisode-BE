package org.sopt.aepisode.auth.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

class JwtConfigTest {

	private static final String SESSION_ID = "550e8400-e29b-41d4-a716-446655440000";

	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
			.withPropertyValues("jwt.issuer=aepisode", "jwt.audience=aepisode-api")
			.withUserConfiguration(JwtConfig.class);

	@Test
	void 유효한_서명_키를_설정하면_HS256으로_JWT를_서명하고_검증할_수_있다() {
		contextRunner.withPropertyValues("jwt.secret=" + generateSecret(32))
				.run(context -> {
					assertThat(context).hasNotFailed();
					Jwt token = encodeToken(context.getBean(JwtEncoder.class), MacAlgorithm.HS256);
					Jwt decoded = context.getBean(JwtDecoder.class).decode(token.getTokenValue());

					assertThat(decoded.getSubject()).isEqualTo("123");
					assertThat(decoded.getClaimAsString("sid")).isEqualTo(SESSION_ID);
					assertThat(decoded.getHeaders().get("alg")).isEqualTo("HS256");
					assertThat(decoded.getHeaders().get("typ")).isEqualTo("at+jwt");
				});
	}

	@Test
	void 다른_키로_서명한_JWT는_검증에_실패한다() {
		contextRunner.withPropertyValues("jwt.secret=" + generateSecret(32))
				.run(context -> {
					SecretKey otherKey = new SecretKeySpec(Base64.getDecoder().decode(generateSecret(32)), "HmacSHA256");
					JwtEncoder otherEncoder = NimbusJwtEncoder.withSecretKey(otherKey)
							.algorithm(MacAlgorithm.HS256)
							.build();
					Jwt token = encodeToken(otherEncoder, MacAlgorithm.HS256);

					assertThatThrownBy(() -> context.getBean(JwtDecoder.class).decode(token.getTokenValue()))
							.isInstanceOf(JwtException.class);
				});
	}

	@Test
	void HS256이_아닌_알고리즘으로_서명한_JWT는_검증에_실패한다() {
		String secret = generateSecret(48);
		contextRunner.withPropertyValues("jwt.secret=" + secret)
				.run(context -> {
					SecretKey otherAlgorithmKey = new SecretKeySpec(Base64.getDecoder().decode(secret), "HmacSHA384");
					JwtEncoder otherEncoder = NimbusJwtEncoder.withSecretKey(otherAlgorithmKey)
							.algorithm(MacAlgorithm.HS384)
							.build();
					Jwt token = encodeToken(otherEncoder, MacAlgorithm.HS384);

					assertThatThrownBy(() -> context.getBean(JwtDecoder.class).decode(token.getTokenValue()))
							.isInstanceOf(JwtException.class);
				});
	}

	@Test
	void 만료_시각이_없는_JWT는_검증에_실패한다() {
		contextRunner.withPropertyValues("jwt.secret=" + generateSecret(32))
				.run(context -> {
					JwtClaimsSet claims = validClaims()
							.claims(values -> values.remove("exp"))
							.build();
					Jwt token = encodeToken(context.getBean(JwtEncoder.class), MacAlgorithm.HS256, claims);

					assertThatThrownBy(() -> context.getBean(JwtDecoder.class).decode(token.getTokenValue()))
							.isInstanceOf(JwtValidationException.class)
							.hasMessageContaining("exp is required");
				});
	}

	@Test
	void 다른_검증_오류_없이_허용_시간_오차를_넘겨_만료된_JWT는_만료_코드로_검증에_실패한다() {
		contextRunner.withPropertyValues("jwt.secret=" + generateSecret(32))
				.run(context -> {
					Instant now = Instant.now();
					JwtClaimsSet claims = validClaims()
							.issuedAt(now.minusSeconds(180))
							.expiresAt(now.minusSeconds(120))
							.build();
					Jwt token = encodeToken(context.getBean(JwtEncoder.class), MacAlgorithm.HS256, claims);

					assertThatThrownBy(() -> context.getBean(JwtDecoder.class).decode(token.getTokenValue()))
							.isInstanceOfSatisfying(JwtValidationException.class, exception ->
									assertThat(exception.getErrors()).extracting(OAuth2Error::getErrorCode)
											.containsExactly(AuthErrorCode.TOKEN_EXPIRED.getCode()));
				});
	}

	@Test
	void 만료_시각이_지나도_허용_시간_오차_이내인_JWT는_검증에_성공한다() {
		contextRunner.withPropertyValues("jwt.secret=" + generateSecret(32))
				.run(context -> {
					Instant now = Instant.now();
					JwtClaimsSet claims = validClaims()
							.issuedAt(now.minusSeconds(180))
							.expiresAt(now.minusSeconds(30))
							.build();
					Jwt token = encodeToken(context.getBean(JwtEncoder.class), MacAlgorithm.HS256, claims);
					Jwt decoded = context.getBean(JwtDecoder.class).decode(token.getTokenValue());

					assertThat(decoded.getSubject()).isEqualTo("123");
				});
	}

	@Test
	void 만료되어도_발급자가_다른_JWT는_만료_코드로_분류하지_않는다() {
		Instant now = Instant.now();
		assertNotExpiredError(validClaims()
				.issuer("other-issuer")
				.issuedAt(now.minusSeconds(180))
				.expiresAt(now.minusSeconds(120))
				.build());
	}

	@Test
	void 만료되어도_유효_시작_시각이_허용_오차를_넘겨_미래인_JWT는_만료_코드로_분류하지_않는다() {
		Instant now = Instant.now();
		assertNotExpiredError(validClaims()
				.issuedAt(now.minusSeconds(180))
				.expiresAt(now.minusSeconds(120))
				.notBefore(now.plusSeconds(120))
				.build());
	}

	@ParameterizedTest
	@ValueSource(ints = {90, 600})
	void 발급_후_60초가_지나도_만료되지_않은_JWT는_검증에_성공한다(int elapsedSeconds) {
		contextRunner.withPropertyValues("jwt.secret=" + generateSecret(32))
				.run(context -> {
					Instant issuedAt = Instant.now().minusSeconds(elapsedSeconds);
					JwtClaimsSet claims = validClaims()
							.issuedAt(issuedAt)
							.expiresAt(issuedAt.plusSeconds(1800))
							.build();
					Jwt token = encodeToken(context.getBean(JwtEncoder.class), MacAlgorithm.HS256, claims);
					Jwt decoded = context.getBean(JwtDecoder.class).decode(token.getTokenValue());

					assertThat(decoded.getSubject()).isEqualTo("123");
				});
	}

	@Test
	void 발급_시각이_미래여도_허용_시간_오차_이내인_JWT는_검증에_성공한다() {
		contextRunner.withPropertyValues("jwt.secret=" + generateSecret(32))
				.run(context -> {
					Instant now = Instant.now();
					JwtClaimsSet claims = validClaims()
							.issuedAt(now.plusSeconds(30))
							.expiresAt(now.plusSeconds(180))
							.build();
					Jwt token = encodeToken(context.getBean(JwtEncoder.class), MacAlgorithm.HS256, claims);
					Jwt decoded = context.getBean(JwtDecoder.class).decode(token.getTokenValue());

					assertThat(decoded.getSubject()).isEqualTo("123");
				});
	}

	@Test
	void 허용_시간_오차를_넘겨_유효_시작_시각이_미래인_JWT는_검증에_실패한다() {
		contextRunner.withPropertyValues("jwt.secret=" + generateSecret(32))
				.run(context -> {
					Instant now = Instant.now();
					JwtClaimsSet claims = validClaims()
							.issuedAt(now)
							.notBefore(now.plusSeconds(120))
							.expiresAt(now.plusSeconds(180))
							.build();
					Jwt token = encodeToken(context.getBean(JwtEncoder.class), MacAlgorithm.HS256, claims);

					assertThatThrownBy(() -> context.getBean(JwtDecoder.class).decode(token.getTokenValue()))
							.isInstanceOf(JwtValidationException.class);
				});
	}

	@ParameterizedTest
	@ValueSource(strings = {"iss", "aud", "sub", "sid", "iat"})
	void 필수_Claim이_없는_JWT는_검증에_실패한다(String claim) {
		contextRunner.withPropertyValues("jwt.secret=" + generateSecret(32))
				.run(context -> {
					JwtClaimsSet claims = validClaims()
							.claims(values -> values.remove(claim))
							.build();
					Jwt token = encodeToken(context.getBean(JwtEncoder.class), MacAlgorithm.HS256, claims);

					assertThatThrownBy(() -> context.getBean(JwtDecoder.class).decode(token.getTokenValue()))
							.isInstanceOf(JwtValidationException.class);
				});
	}

	@ParameterizedTest
	@ValueSource(strings = {"iss", "sub", "sid"})
	void 식별자_Claim이_공백인_JWT는_검증에_실패한다(String claim) {
		contextRunner.withPropertyValues("jwt.secret=" + generateSecret(32))
				.run(context -> {
					JwtClaimsSet claims = validClaims().claim(claim, " ").build();
					Jwt token = encodeToken(context.getBean(JwtEncoder.class), MacAlgorithm.HS256, claims);

					assertThatThrownBy(() -> context.getBean(JwtDecoder.class).decode(token.getTokenValue()))
							.isInstanceOf(JwtValidationException.class);
				});
	}

	@Test
	void 발급자가_다른_JWT는_검증에_실패한다() {
		assertInvalidClaims(validClaims().issuer("other-issuer").build());
	}

	@Test
	void 사용_대상이_다른_JWT는_검증에_실패한다() {
		assertInvalidClaims(validClaims().audience(List.of("other-api")).build());
	}

	@ParameterizedTest
	@ValueSource(strings = {"2147483648", "9223372036854775807", "-9223372036854775808"})
	void Long_범위의_사용자_식별자를_가진_JWT는_검증에_성공한다(String subject) {
		contextRunner.withPropertyValues("jwt.secret=" + generateSecret(32))
				.run(context -> {
					Jwt token = encodeToken(context.getBean(JwtEncoder.class), MacAlgorithm.HS256,
							validClaims().subject(subject).build());
					Jwt decoded = context.getBean(JwtDecoder.class).decode(token.getTokenValue());

					assertThat(decoded.getSubject()).isEqualTo(subject);
				});
	}

	@ParameterizedTest
	@ValueSource(strings = {"test-user", "1.5", "9223372036854775808", "-9223372036854775809", "01", "+1", "-0"})
	void 사용자_식별자가_유효한_Long_문자열이_아니면_JWT_검증에_실패한다(String subject) {
		assertInvalidClaims(validClaims().subject(subject).build());
	}

	@Test
	void 세션_식별자가_문자열이_아닌_JWT는_검증에_실패한다() {
		assertInvalidClaims(validClaims().claim("sid", 1).build());
	}

	@ParameterizedTest
	@ValueSource(strings = {"test-session", "1-1-1-1-1", "550E8400-E29B-41D4-A716-446655440000"})
	void 세션_식별자가_표준_UUID_문자열이_아니면_JWT_검증에_실패한다(String sessionId) {
		assertInvalidClaims(validClaims().claim("sid", sessionId).build());
	}

	@Test
	void 허용_시간_오차를_넘겨_발급_시각이_미래인_JWT는_검증에_실패한다() {
		Instant now = Instant.now();
		assertInvalidClaims(validClaims()
				.issuedAt(now.plusSeconds(120))
				.expiresAt(now.plusSeconds(180))
				.build());
	}

	@ParameterizedTest
	@ValueSource(strings = {"JWT", "refresh+jwt"})
	void Access_Token_유형이_아닌_JWT는_검증에_실패한다(String type) {
		contextRunner.withPropertyValues("jwt.secret=" + generateSecret(32))
				.run(context -> {
					JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).type(type).build();
					Jwt token = context.getBean(JwtEncoder.class)
							.encode(JwtEncoderParameters.from(header, validClaims().build()));

					assertThatThrownBy(() -> context.getBean(JwtDecoder.class).decode(token.getTokenValue()))
							.isInstanceOf(JwtValidationException.class);
				});
	}

	@Test
	void 유형이_없는_JWT는_검증에_실패한다() {
		contextRunner.withPropertyValues("jwt.secret=" + generateSecret(32))
				.run(context -> {
					JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
					Jwt token = context.getBean(JwtEncoder.class)
							.encode(JwtEncoderParameters.from(header, validClaims().build()));

					assertThatThrownBy(() -> context.getBean(JwtDecoder.class).decode(token.getTokenValue()))
							.isInstanceOf(JwtValidationException.class);
				});
	}

	@Test
	void JWT_SECRET을_설정하지_않으면_컨텍스트_시작에_실패한다() {
		contextRunner
				.withInitializer(context -> {
					MutablePropertySources propertySources = context.getEnvironment().getPropertySources();
					propertySources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
					propertySources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
				})
				.run(context -> assertThat(context).hasFailed());
	}

	@Test
	void Base64_형식이_아닌_서명_키를_설정하면_컨텍스트_시작에_실패한다() {
		contextRunner.withPropertyValues("jwt.secret=invalid-base64!")
				.run(context -> {
					assertThat(context).hasFailed();
					assertThat(context.getStartupFailure())
							.hasRootCauseMessage("JWT_SECRET은 유효한 Base64 문자열이어야 합니다.");
				});
	}

	@ParameterizedTest
	@ValueSource(ints = {0, 31})
	void 디코딩한_서명_키가_32바이트_미만이면_컨텍스트_시작에_실패한다(int keyLength) {
		contextRunner.withPropertyValues("jwt.secret=" + generateSecret(keyLength))
				.run(context -> {
					assertThat(context).hasFailed();
					assertThat(context.getStartupFailure())
							.hasRootCauseMessage("JWT_SECRET을 디코딩한 키는 최소 32바이트여야 합니다.");
				});
	}

	private Jwt encodeToken(JwtEncoder encoder, MacAlgorithm algorithm) {
		return encodeToken(encoder, algorithm, validClaims().build());
	}

	private JwtClaimsSet.Builder validClaims() {
		Instant now = Instant.now();
		return JwtClaimsSet.builder()
				.issuer("aepisode")
				.audience(List.of("aepisode-api"))
				.subject("123")
				.claim("sid", SESSION_ID)
				.issuedAt(now)
				.expiresAt(now.plusSeconds(60));
	}

	private Jwt encodeToken(JwtEncoder encoder, MacAlgorithm algorithm, JwtClaimsSet claims) {
		return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(algorithm).type("at+jwt").build(), claims));
	}

	private void assertInvalidClaims(JwtClaimsSet claims) {
		contextRunner.withPropertyValues("jwt.secret=" + generateSecret(32))
				.run(context -> {
					Jwt token = encodeToken(context.getBean(JwtEncoder.class), MacAlgorithm.HS256, claims);

					assertThatThrownBy(() -> context.getBean(JwtDecoder.class).decode(token.getTokenValue()))
							.isInstanceOf(JwtValidationException.class);
				});
	}

	private void assertNotExpiredError(JwtClaimsSet claims) {
		contextRunner.withPropertyValues("jwt.secret=" + generateSecret(32))
				.run(context -> {
					Jwt token = encodeToken(context.getBean(JwtEncoder.class), MacAlgorithm.HS256, claims);

					assertThatThrownBy(() -> context.getBean(JwtDecoder.class).decode(token.getTokenValue()))
							.isInstanceOfSatisfying(JwtValidationException.class, exception ->
									assertThat(exception.getErrors()).extracting(OAuth2Error::getErrorCode)
											.doesNotContain(AuthErrorCode.TOKEN_EXPIRED.getCode()));
				});
	}

	private String generateSecret(int keyLength) {
		byte[] key = new byte[keyLength];
		new SecureRandom().nextBytes(key);
		return Base64.getEncoder().encodeToString(key);
	}
}
