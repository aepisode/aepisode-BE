package org.sopt.aepisode.auth.infrastructure.apple;

import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import com.nimbusds.jose.util.ResourceRetriever;
import com.nimbusds.jwt.SignedJWT;
import java.net.MalformedURLException;
import java.net.URI;
import java.text.ParseException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.sopt.aepisode.auth.domain.SocialProvider;
import org.sopt.aepisode.auth.domain.VerifiedSocialUser;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.auth.service.SocialTokenVerifier;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.MappedJwtClaimSetConverter;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.util.StringUtils;

public class AppleIdentityTokenVerifier implements SocialTokenVerifier {

	private static final String ISSUER = "https://appleid.apple.com";
	private static final String JWK_SET_URI = ISSUER + "/auth/keys";
	private static final Duration CLOCK_SKEW = Duration.ofSeconds(60);
	private static final Duration HTTP_CONNECT_TIMEOUT = Duration.ofSeconds(3);
	private static final Duration HTTP_READ_TIMEOUT = Duration.ofSeconds(5);
	private static final Duration KEY_CACHE_TTL = Duration.ofHours(1);
	private static final Duration KEY_REQUEST_INTERVAL = Duration.ofSeconds(30);
	private static final Duration KEY_REFRESH_LOCK_TIMEOUT = Duration.ofSeconds(10);

	private final NimbusJwtDecoder decoder;

	public AppleIdentityTokenVerifier(String clientId) {
		this(clientId, new DefaultResourceRetriever(
				(int) HTTP_CONNECT_TIMEOUT.toMillis(), (int) HTTP_READ_TIMEOUT.toMillis(),
				JWKSourceBuilder.DEFAULT_HTTP_SIZE_LIMIT
		), KEY_CACHE_TTL, KEY_REQUEST_INTERVAL);
	}

	AppleIdentityTokenVerifier(
			String clientId, ResourceRetriever resourceRetriever, Duration keyCacheTtl, Duration keyRequestInterval
	) {
		this.decoder = NimbusJwtDecoder.withJwkSource(createKeySource(resourceRetriever, keyCacheTtl, keyRequestInterval))
				.jwsAlgorithm(SignatureAlgorithm.RS256)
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
				new JwtClaimValidator<List<String>>(JwtClaimNames.AUD,
						audience -> List.of(clientId).equals(audience)),
				new JwtClaimValidator<Object>(JwtClaimNames.SUB, this::isValidIdentifier),
				new JwtClaimValidator<Instant>(JwtClaimNames.IAT, this::isValidIssuedAt)
		));
	}

	private static JWKSource<SecurityContext> createKeySource(
			ResourceRetriever resourceRetriever, Duration keyCacheTtl, Duration keyRequestInterval
	) {
		try {
			// 알 수 없는 kid로 공개키 갱신을 반복 유도해도 외부 호출이 계속 늘어나지 않도록 제한한다.
			return JWKSourceBuilder.<SecurityContext>create(URI.create(JWK_SET_URI).toURL(), resourceRetriever)
					.cache(keyCacheTtl.toMillis(), KEY_REFRESH_LOCK_TIMEOUT.toMillis())
					.refreshAheadCache(false)
					.rateLimited(keyRequestInterval.toMillis())
					.outageTolerant(false)
					.build();
		} catch (MalformedURLException exception) {
			throw new IllegalArgumentException("Apple 공개키 주소가 올바르지 않습니다.", exception);
		}
	}

	@Override
	public SocialProvider provider() {
		return SocialProvider.APPLE;
	}

	@Override
	public VerifiedSocialUser verify(String identityToken, String expectedNonce) {
		if (!StringUtils.hasText(identityToken) || !StringUtils.hasText(expectedNonce)
				|| !hasValidTokenFormat(identityToken)) {
			throw new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
		}

		Jwt jwt;
		try {
			jwt = decoder.decode(identityToken);
		} catch (BadJwtException exception) {
			throw new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
		} catch (JwtException exception) {
			throw new BusinessException(AuthErrorCode.SOCIAL_LOGIN_SERVER_ERROR);
		}

		// 발급 여부와 유효 기간은 공통 로그인 흐름에서 확인하고, 여기서는 서명된 nonce 클레임과 대조한다.
		if (!expectedNonce.equals(jwt.getClaims().get("nonce"))) {
			throw new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
		}

		Object emailClaim = jwt.getClaims().get("email");
		if (emailClaim != null && !(emailClaim instanceof String)) {
			throw new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
		}
		Object emailVerifiedClaim = jwt.getClaims().get("email_verified");
		boolean emailVerified = Boolean.TRUE.equals(emailVerifiedClaim) || "true".equals(emailVerifiedClaim);
		String loginEmail = emailVerified && emailClaim instanceof String email && StringUtils.hasText(email)
				? email : null;
		return new VerifiedSocialUser(provider(), jwt.getSubject(), loginEmail);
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
