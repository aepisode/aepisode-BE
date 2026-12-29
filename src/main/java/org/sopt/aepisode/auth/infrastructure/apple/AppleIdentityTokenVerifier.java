package org.sopt.aepisode.auth.infrastructure.apple;

import com.nimbusds.jwt.SignedJWT;
import java.text.ParseException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.sopt.aepisode.auth.domain.SocialProvider;
import org.sopt.aepisode.auth.domain.VerifiedSocialUser;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.MappedJwtClaimSetConverter;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestOperations;

public class AppleIdentityTokenVerifier {

	private static final String ISSUER = "https://appleid.apple.com";
	private static final String JWK_SET_URI = ISSUER + "/auth/keys";
	private static final Duration CLOCK_SKEW = Duration.ofSeconds(60);

	private final NimbusJwtDecoder decoder;

	public AppleIdentityTokenVerifier(String clientId, RestOperations restOperations) {
		this.decoder = NimbusJwtDecoder.withJwkSetUri(JWK_SET_URI)
				.jwsAlgorithm(SignatureAlgorithm.RS256)
				.restOperations(restOperations)
				.build();

		JwtTimestampValidator timestampValidator = new JwtTimestampValidator(CLOCK_SKEW);
		timestampValidator.setAllowEmptyExpiryClaim(false);

		MappedJwtClaimSetConverter claimSetConverter = MappedJwtClaimSetConverter.withDefaults(Map.of());
		decoder.setClaimSetConverter(claims -> {
			Map<String, Object> convertedClaims = claimSetConverter.convert(claims);
			// 누락된 발급 시각이 기본 변환 과정에서 만료 시각으로부터 보충되는 것을 방지한다.
			if (claims.get(JwtClaimNames.IAT) == null) {
				convertedClaims.remove(JwtClaimNames.IAT);
			}
			return convertedClaims;
		});

		decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
				timestampValidator,
				new JwtIssuerValidator(ISSUER),
				new JwtAudienceValidator(clientId),
				new JwtClaimValidator<Object>(JwtClaimNames.SUB, this::isValidIdentifier),
				new JwtClaimValidator<Instant>(JwtClaimNames.IAT, this::isValidIssuedAt)
		));
	}

	public VerifiedSocialUser verify(String identityToken, String expectedNonce) {
		if (!StringUtils.hasText(identityToken) || !StringUtils.hasText(expectedNonce)
				|| !hasValidTokenFormat(identityToken)) {
			throw new BusinessException(AuthErrorCode.INVALID_SOCIAL_TOKEN);
		}

		Jwt jwt;
		try {
			jwt = decoder.decode(identityToken);
		} catch (BadJwtException exception) {
			throw new BusinessException(AuthErrorCode.INVALID_SOCIAL_TOKEN);
		} catch (JwtException exception) {
			throw new BusinessException(AuthErrorCode.SOCIAL_AUTHENTICATION_UNAVAILABLE);
		}

		// expectedNonce에는 요청에서 받은 값을 그대로 사용하지 않고 서버가 발급한 로그인 요청에 대응하는 값을 전달해야 한다.
		if (!expectedNonce.equals(jwt.getClaims().get("nonce"))) {
			throw new BusinessException(AuthErrorCode.INVALID_SOCIAL_TOKEN);
		}

		return new VerifiedSocialUser(SocialProvider.APPLE, jwt.getSubject());
	}

	private boolean hasValidTokenFormat(String identityToken) {
		try {
			SignedJWT token = SignedJWT.parse(identityToken);
			Map<String, Object> claims = token.getPayload().toJSONObject();
			// Nimbus는 숫자형 sub를 문자열로 변환하므로 서명 검증 전에 원본 자료형을 검사한다.
			return isValidIdentifier(token.getHeader().getKeyID())
					&& claims != null
					&& isValidIdentifier(claims.get(JwtClaimNames.SUB));
		} catch (ParseException exception) {
			return false;
		}
	}

	private boolean isValidIdentifier(Object claim) {
		return claim instanceof String identifier && StringUtils.hasText(identifier);
	}

	private boolean isValidIssuedAt(Instant issuedAt) {
		return issuedAt != null && !issuedAt.isAfter(Instant.now().plus(CLOCK_SKEW));
	}
}
