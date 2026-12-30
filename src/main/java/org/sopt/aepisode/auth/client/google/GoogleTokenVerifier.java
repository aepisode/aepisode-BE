package org.sopt.aepisode.auth.client.google;

import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.jwk.source.RateLimitReachedException;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import java.net.MalformedURLException;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.sopt.aepisode.auth.domain.SocialProvider;
import org.sopt.aepisode.auth.domain.VerifiedSocialUser;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.auth.service.SocialTokenVerifier;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Slf4j
@Component
public class GoogleTokenVerifier implements SocialTokenVerifier {

	private static final String GOOGLE_JWK_SET_URI = "https://www.googleapis.com/oauth2/v3/certs";
	private static final Set<String> GOOGLE_ISSUERS = Set.of("https://accounts.google.com", "accounts.google.com");
	private static final String NONCE_CLAIM = "nonce";
	private static final Duration CLOCK_SKEW = Duration.ofSeconds(60);
	private static final Duration HTTP_TIMEOUT = Duration.ofSeconds(3);
	private static final Duration KEY_CACHE_TTL = Duration.ofHours(1);
	private static final Duration KEY_REQUEST_INTERVAL = Duration.ofSeconds(30);
	// 이 시간 동안은 Google이 폐기한 키도 믿게 되므로, 일시적인 장애를 넘길 만큼만 짧게 둔다.
	private static final Duration KEY_OUTAGE_TOLERANCE = Duration.ofHours(4);
	private static final Duration KEY_REFRESH_LOCK_TIMEOUT = Duration.ofSeconds(10);

	private final JwtDecoder googleJwtDecoder;

	@Autowired
	public GoogleTokenVerifier(@Value("${auth.google.client-ids}") List<String> clientIds) {
		this(clientIds, GOOGLE_JWK_SET_URI, KEY_CACHE_TTL, KEY_REQUEST_INTERVAL);
	}

	GoogleTokenVerifier(
			List<String> clientIds, String jwkSetUri, Duration keyCacheTtl, Duration keyRequestInterval
	) {
		if (clientIds.isEmpty() || !clientIds.stream().allMatch(StringUtils::hasText)) {
			throw new IllegalArgumentException("GOOGLE_CLIENT_IDS에 Google 클라이언트 ID를 설정해야 합니다.");
		}
		// Bean으로 등록하면 우리 Access Token을 검증하는 JwtDecoder와 섞일 수 있어 이 클래스 안에서만 사용한다.
		this.googleJwtDecoder = createDecoder(Set.copyOf(clientIds), jwkSetUri, keyCacheTtl, keyRequestInterval);
	}

	@Override
	public SocialProvider provider() {
		return SocialProvider.GOOGLE;
	}

	@Override
	public VerifiedSocialUser verify(String idToken, String expectedNonce) {
		Jwt jwt = decode(idToken);
		validateNonce(jwt, expectedNonce);
		// Google이 확인하지 않은 이메일은 다른 사람의 주소일 수 있어 저장 대상으로 넘기지 않는다.
		boolean emailVerified = Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified"));
		String email = emailVerified ? jwt.getClaimAsString("email") : null;
		return new VerifiedSocialUser(SocialProvider.GOOGLE, jwt.getSubject(), email);
	}

	private void validateNonce(Jwt jwt, String expectedNonce) {
		// 토큰에 nonce가 없을 때 기대 값도 비어 있으면 같은 값으로 통과할 수 있어 빈 값을 먼저 막는다.
		if (!StringUtils.hasText(expectedNonce) || !expectedNonce.equals(jwt.getClaimAsString(NONCE_CLAIM))) {
			throw new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
		}
	}

	private Jwt decode(String idToken) {
		try {
			return googleJwtDecoder.decode(idToken);
		} catch (BadJwtException exception) {
			throw new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
		} catch (JwtException exception) {
			// BadJwtException이 아니면 토큰이 아니라 공개키를 얻지 못한 문제다. 401로 답하면 정상 사용자의 토큰을 잘못됐다고 알리게 된다.
			logKeyFailure(rootCause(exception));
			throw new BusinessException(AuthErrorCode.SOCIAL_LOGIN_SERVER_ERROR);
		}
	}

	private static JwtDecoder createDecoder(
			Set<String> clientIds, String jwkSetUri, Duration keyCacheTtl, Duration keyRequestInterval
	) {
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSource(
						createKeySource(jwkSetUri, keyCacheTtl, keyRequestInterval))
				.jwsAlgorithm(SignatureAlgorithm.RS256)
				.build();

		JwtTimestampValidator timestampValidator = new JwtTimestampValidator(CLOCK_SKEW);
		timestampValidator.setAllowEmptyExpiryClaim(false);
		decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
				timestampValidator,
				new JwtClaimValidator<Object>(JwtClaimNames.ISS,
						issuer -> issuer != null && GOOGLE_ISSUERS.contains(issuer.toString())),
				new JwtClaimValidator<List<String>>(JwtClaimNames.AUD,
						audience -> audience != null && audience.stream().anyMatch(clientIds::contains)),
				new JwtClaimValidator<String>(JwtClaimNames.SUB, StringUtils::hasText)
		));
		return decoder;
	}

	private static JWKSource<SecurityContext> createKeySource(
			String jwkSetUri, Duration keyCacheTtl, Duration keyRequestInterval
	) {
		int timeoutMillis = (int) HTTP_TIMEOUT.toMillis();
		DefaultResourceRetriever retriever = new DefaultResourceRetriever(
				timeoutMillis, timeoutMillis, JWKSourceBuilder.DEFAULT_HTTP_SIZE_LIMIT
		);
		try {
			// withJwkSetUri의 기본 설정은 모르는 키 번호가 올 때마다 Google을 호출한다.
			// 로그인 API는 인증 없이 부를 수 있으므로, 위조 토큰으로 외부 호출이 늘지 않게 횟수를 제한한다.
			return JWKSourceBuilder.<SecurityContext>create(URI.create(jwkSetUri).toURL(), retriever)
					.cache(keyCacheTtl.toMillis(), KEY_REFRESH_LOCK_TIMEOUT.toMillis())
					.refreshAheadCache(false)
					.rateLimited(keyRequestInterval.toMillis())
					.outageTolerant(KEY_OUTAGE_TOLERANCE.toMillis())
					.build();
		} catch (MalformedURLException exception) {
			throw new IllegalArgumentException("Google 공개키 주소가 올바르지 않습니다.", exception);
		}
	}

	private static void logKeyFailure(Throwable cause) {
		// 위조 토큰 때문에 요청 횟수 제한에 걸린 것을 Google 장애로 오해하지 않게 나눠 남긴다.
		if (cause instanceof RateLimitReachedException) {
			log.warn("Google public key refresh is rate limited");
			return;
		}
		log.warn("Google public key is unavailable: {}", cause.getClass().getSimpleName());
	}

	private static Throwable rootCause(Throwable throwable) {
		Throwable cause = throwable;
		while (cause.getCause() != null) {
			cause = cause.getCause();
		}
		return cause;
	}
}
