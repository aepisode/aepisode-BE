package org.sopt.aepisode.auth.config;

import java.util.Base64;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

@Configuration
public class JwtConfig {

	private static final int MINIMUM_KEY_LENGTH_BYTES = 32;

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
	public JwtDecoder jwtDecoder(SecretKey jwtSigningKey) {
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(jwtSigningKey)
				.macAlgorithm(MacAlgorithm.HS256)
				.build();

		JwtTimestampValidator timestampValidator = new JwtTimestampValidator();
		timestampValidator.setAllowEmptyExpiryClaim(false);
		decoder.setJwtValidator(JwtValidators.createDefaultWithValidators(List.of(timestampValidator)));

		return decoder;
	}
}
