package org.sopt.aepisode.auth.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.StandardEnvironment;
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

	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
			.withUserConfiguration(JwtConfig.class);

	@Test
	void 유효한_서명_키를_설정하면_HS256으로_JWT를_서명하고_검증할_수_있다() {
		contextRunner.withPropertyValues("jwt.secret=" + generateSecret(32))
				.run(context -> {
					assertThat(context).hasNotFailed();
					Jwt token = encodeToken(context.getBean(JwtEncoder.class), MacAlgorithm.HS256);
					Jwt decoded = context.getBean(JwtDecoder.class).decode(token.getTokenValue());

					assertThat(decoded.getSubject()).isEqualTo("test-user");
					assertThat(decoded.getHeaders().get("alg")).isEqualTo("HS256");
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
					JwtClaimsSet claims = JwtClaimsSet.builder()
							.subject("test-user")
							.issuedAt(Instant.now())
							.build();
					Jwt token = encodeToken(context.getBean(JwtEncoder.class), MacAlgorithm.HS256, claims);

					assertThatThrownBy(() -> context.getBean(JwtDecoder.class).decode(token.getTokenValue()))
							.isInstanceOf(JwtValidationException.class)
							.hasMessageContaining("exp is required");
				});
	}

	@Test
	void 허용_시간_오차를_넘겨_만료된_JWT는_검증에_실패한다() {
		contextRunner.withPropertyValues("jwt.secret=" + generateSecret(32))
				.run(context -> {
					Instant now = Instant.now();
					JwtClaimsSet claims = JwtClaimsSet.builder()
							.subject("test-user")
							.issuedAt(now.minusSeconds(180))
							.expiresAt(now.minusSeconds(120))
							.build();
					Jwt token = encodeToken(context.getBean(JwtEncoder.class), MacAlgorithm.HS256, claims);

					assertThatThrownBy(() -> context.getBean(JwtDecoder.class).decode(token.getTokenValue()))
							.isInstanceOf(JwtValidationException.class);
				});
	}

	@Test
	void 허용_시간_오차를_넘겨_유효_시작_시각이_미래인_JWT는_검증에_실패한다() {
		contextRunner.withPropertyValues("jwt.secret=" + generateSecret(32))
				.run(context -> {
					Instant now = Instant.now();
					JwtClaimsSet claims = JwtClaimsSet.builder()
							.subject("test-user")
							.issuedAt(now)
							.notBefore(now.plusSeconds(120))
							.expiresAt(now.plusSeconds(180))
							.build();
					Jwt token = encodeToken(context.getBean(JwtEncoder.class), MacAlgorithm.HS256, claims);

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
		Instant now = Instant.now();
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.subject("test-user")
				.issuedAt(now)
				.expiresAt(now.plusSeconds(60))
				.build();
		return encodeToken(encoder, algorithm, claims);
	}

	private Jwt encodeToken(JwtEncoder encoder, MacAlgorithm algorithm, JwtClaimsSet claims) {
		return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(algorithm).build(), claims));
	}

	private String generateSecret(int keyLength) {
		byte[] key = new byte[keyLength];
		new SecureRandom().nextBytes(key);
		return Base64.getEncoder().encodeToString(key);
	}
}
