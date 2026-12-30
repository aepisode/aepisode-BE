package org.sopt.aepisode.auth.config;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtTypeValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.MappedJwtClaimSetConverter;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

@Configuration
public class JwtConfig {

	private static final int MINIMUM_KEY_LENGTH_BYTES = 32;
	private static final Duration CLOCK_SKEW = Duration.ofSeconds(60);

	@Bean
	public SecretKey jwtSigningKey(@Value("${jwt.secret}") String secret) {
		byte[] keyBytes;
		try {
			keyBytes = Base64.getDecoder().decode(secret);
		} catch (IllegalArgumentException exception) {
			throw new IllegalArgumentException("JWT_SECRET은 유효한 Base64 문자열이어야 합니다.");
		}

		if (keyBytes.length < MINIMUM_KEY_LENGTH_BYTES) {
			throw new IllegalArgumentException("JWT_SECRET을 디코딩한 키는 최소 32바이트여야 합니다.");
		}

		return new SecretKeySpec(keyBytes, "HmacSHA256");
	}

	@Bean
	public JwtEncoder jwtEncoder(SecretKey jwtSigningKey) {
		return NimbusJwtEncoder.withSecretKey(jwtSigningKey)
				.algorithm(MacAlgorithm.HS256)
				.build();
	}

	@Bean
	public JwtDecoder jwtDecoder(
			SecretKey jwtSigningKey,
			@Value("${jwt.issuer}") String issuer,
			@Value("${jwt.audience}") String audience
	) {
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(jwtSigningKey)
				.macAlgorithm(MacAlgorithm.HS256)
				.validateType(false)
				.build();

		MappedJwtClaimSetConverter claimSetConverter = MappedJwtClaimSetConverter.withDefaults(Map.of());
		decoder.setClaimSetConverter(claims -> {
			Map<String, Object> convertedClaims = claimSetConverter.convert(claims);
			// 기본 변환기가 누락된 iat를 exp로부터 보충하면 실제 발급 시각의 존재를 검증할 수 없다.
			if (claims.get(JwtClaimNames.IAT) == null) {
				convertedClaims.remove(JwtClaimNames.IAT);
			}
			return convertedClaims;
		});

		// 기본 JWT 유형 대신 Access Token 유형을 명시적으로 검증한다.
		JwtTypeValidator typeValidator = new JwtTypeValidator("at+jwt");
		typeValidator.setAllowEmpty(false);
		List<OAuth2TokenValidator<Jwt>> claimValidators = List.of(
				typeValidator,
				new JwtClaimValidator<Instant>(JwtClaimNames.IAT, this::isValidIssuedAt),
				new JwtIssuerValidator(issuer),
				new JwtAudienceValidator(audience),
				new JwtClaimValidator<Object>(JwtClaimNames.SUB, this::isValidUserId),
				new JwtClaimValidator<Object>("sid", this::isValidSessionId)
		);
		decoder.setJwtValidator(jwt -> validateToken(jwt, claimValidators));

		return decoder;
	}

	private OAuth2TokenValidatorResult validateToken(Jwt jwt, List<OAuth2TokenValidator<Jwt>> claimValidators) {
		Instant now = Instant.now();
		JwtTimestampValidator timestampValidator = new JwtTimestampValidator(CLOCK_SKEW);
		timestampValidator.setAllowEmptyExpiryClaim(false);
		timestampValidator.setClock(Clock.fixed(now, ZoneOffset.UTC));

		List<OAuth2TokenValidator<Jwt>> validators = new ArrayList<>(claimValidators);
		validators.add(timestampValidator);
		OAuth2TokenValidatorResult result = JwtValidators.createDefaultWithValidators(validators).validate(jwt);

		if (result.getErrors().size() == 1
				&& jwt.getExpiresAt() != null && now.minus(CLOCK_SKEW).isAfter(jwt.getExpiresAt())
				&& (jwt.getNotBefore() == null || !now.plus(CLOCK_SKEW).isBefore(jwt.getNotBefore()))) {
			return OAuth2TokenValidatorResult.failure(new OAuth2Error(AuthErrorCode.TOKEN_EXPIRED.getCode()));
		}
		return result;
	}

	private boolean isValidIssuedAt(Instant issuedAt) {
		// 과거 발급 시각은 제한하지 않고 토큰 만료 여부는 exp 검증에 맡긴다.
		return issuedAt != null && !issuedAt.isAfter(Instant.now().plus(CLOCK_SKEW));
	}

	private boolean isValidUserId(Object claim) {
		if (!(claim instanceof String userId)) {
			return false;
		}
		try {
			// 동일한 사용자 ID가 01, +1 등 여러 문자열로 표현되지 않도록 한다.
			return Long.toString(Long.parseLong(userId)).equals(userId);
		} catch (NumberFormatException exception) {
			return false;
		}
	}

	private boolean isValidSessionId(Object claim) {
		if (!(claim instanceof String sessionId)) {
			return false;
		}
		try {
			// UUID.fromString은 축약된 형식도 허용하므로 표준 문자열 표현과 일치하는지 확인한다.
			return UUID.fromString(sessionId).toString().equals(sessionId);
		} catch (IllegalArgumentException exception) {
			return false;
		}
	}
}
