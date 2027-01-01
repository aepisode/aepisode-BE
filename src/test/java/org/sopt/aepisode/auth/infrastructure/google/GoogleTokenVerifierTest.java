package org.sopt.aepisode.auth.infrastructure.google;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.sopt.aepisode.auth.domain.SocialProvider;
import org.sopt.aepisode.auth.domain.VerifiedSocialUser;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.PropertyPlaceholderAutoConfiguration;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.oauth2.jwt.JwtDecoder;

class GoogleTokenVerifierTest {

	private static final String CLIENT_ID = "test-web-client-id";
	private static final String OTHER_CLIENT_ID = "test-other-client-id";
	private static final String SUBJECT = "110169484474386276334";
	private static final String NONCE = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";
	private static final String EMAIL = "guardian@example.com";
	private static final Duration KEY_CACHE_TTL = Duration.ofHours(1);
	private static final Duration KEY_REQUEST_INTERVAL = Duration.ofSeconds(30);

	private static RSAKey googleKey;
	private static RSAKey attackerKey;

	private final AtomicInteger keyRequestCount = new AtomicInteger();
	// 쉼표 구분과 빠진 설정값 처리를 실제 애플리케이션과 같게 맞춘다.
	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
			.withInitializer(context -> context.getBeanFactory()
					.setConversionService(ApplicationConversionService.getSharedInstance()))
			.withConfiguration(AutoConfigurations.of(PropertyPlaceholderAutoConfiguration.class))
			.withUserConfiguration(GoogleTokenVerifier.class);

	private volatile RSAKey servedKey;
	private volatile int responseStatus;
	private HttpServer keyServer;
	private GoogleTokenVerifier verifier;

	@BeforeAll
	static void generateKeys() throws JOSEException {
		googleKey = new RSAKeyGenerator(2048).keyID("google-key").generate();
		attackerKey = new RSAKeyGenerator(2048).keyID("google-key").generate();
	}

	@BeforeEach
	void startKeyServer() throws IOException, URISyntaxException {
		servedKey = googleKey;
		responseStatus = 200;
		keyServer = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		keyServer.createContext("/certs", exchange -> {
			keyRequestCount.incrementAndGet();
			byte[] body = new JWKSet(servedKey.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(responseStatus, body.length);
			exchange.getResponseBody().write(body);
			exchange.close();
		});
		keyServer.start();
		verifier = createVerifier(keyServer.getAddress().getPort(), KEY_CACHE_TTL, KEY_REQUEST_INTERVAL);
	}

	@AfterEach
	void stopKeyServer() {
		keyServer.stop(0);
	}

	@Test
	void 유효한_Google_토큰이면_사용자_번호와_이메일을_반환한다() throws JOSEException {
		VerifiedSocialUser user = verifier.verify(validToken(), NONCE);

		assertThat(verifier.provider()).isEqualTo(SocialProvider.GOOGLE);
		assertThat(user.provider()).isEqualTo(SocialProvider.GOOGLE);
		assertThat(user.subject()).isEqualTo(SUBJECT);
		assertThat(user.loginEmail()).isEqualTo(EMAIL);
	}

	@ParameterizedTest
	@ValueSource(strings = {"https://accounts.google.com", "accounts.google.com"})
	void Google이_사용하는_두_발급자_표기를_모두_허용한다(String issuer) throws JOSEException {
		String token = token(claims -> claims.issuer(issuer));

		assertThat(verifier.verify(token, NONCE).subject()).isEqualTo(SUBJECT);
	}

	@ParameterizedTest
	@ValueSource(strings = {CLIENT_ID, OTHER_CLIENT_ID})
	void 등록한_클라이언트_ID가_여러_개면_모두_허용한다(String clientId) throws JOSEException {
		String token = token(claims -> claims.audience(clientId));

		assertThat(verifier.verify(token, NONCE).subject()).isEqualTo(SUBJECT);
	}

	@Test
	void 이메일이_확인되지_않았으면_이메일_없이_로그인할_수_있다() throws JOSEException {
		String unverified = token(claims -> claims.claim("email_verified", false));
		String unknown = token(claims -> claims.claim("email_verified", null));

		assertThat(verifier.verify(unverified, NONCE)).isEqualTo(new VerifiedSocialUser(SocialProvider.GOOGLE, SUBJECT));
		assertThat(verifier.verify(unknown, NONCE)).isEqualTo(new VerifiedSocialUser(SocialProvider.GOOGLE, SUBJECT));
	}

	@Test
	void 이메일이_없는_토큰이어도_로그인할_수_있다() throws JOSEException {
		String token = token(claims -> claims.claim("email", null).claim("email_verified", null));

		assertThat(verifier.verify(token, NONCE).loginEmail()).isNull();
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {"https://accounts.example.com", "https://accounts.google.com.example.com"})
	void 발급자가_Google이_아니면_인증에_실패한다(String issuer) throws JOSEException {
		assertInvalidCredentials(token(claims -> claims.issuer(issuer)));
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = "another-app-client-id")
	void 다른_앱에서_발급받은_토큰이면_인증에_실패한다(String audience) throws JOSEException {
		assertInvalidCredentials(token(claims -> claims.audience(audience)));
	}

	@Test
	void 허용_오차보다_오래_전에_만료된_토큰이면_인증에_실패한다() throws JOSEException {
		assertInvalidCredentials(token(claims -> claims.expirationTime(secondsFromNow(-90))));
	}

	@Test
	void 만료_후_60초_허용_오차_안이면_로그인할_수_있다() throws JOSEException {
		String token = token(claims -> claims.expirationTime(secondsFromNow(-30)));

		assertThat(verifier.verify(token, NONCE).subject()).isEqualTo(SUBJECT);
	}

	@Test
	void 만료_시각이_없는_토큰이면_인증에_실패한다() throws JOSEException {
		assertInvalidCredentials(token(claims -> claims.expirationTime(null)));
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = " ")
	void 사용자_번호가_없는_토큰이면_인증에_실패한다(String subject) throws JOSEException {
		assertInvalidCredentials(token(claims -> claims.subject(subject)));
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB")
	void 토큰의_nonce가_없거나_기대_값과_다르면_인증에_실패한다(String nonce) throws JOSEException {
		assertInvalidCredentials(token(claims -> claims.claim("nonce", nonce)));
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = " ")
	void 기대하는_nonce가_비어_있으면_토큰의_nonce가_같아도_인증에_실패한다(String expectedNonce) throws JOSEException {
		String token = token(claims -> claims.claim("nonce", expectedNonce));

		assertThatThrownBy(() -> verifier.verify(token, expectedNonce))
				.isInstanceOfSatisfying(BusinessException.class, exception ->
						assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS));
	}

	@Test
	void Google_키로_서명하지_않은_토큰이면_인증에_실패한다() throws JOSEException {
		assertInvalidCredentials(sign(attackerKey, "google-key", validClaims().build()));
	}

	@Test
	void RS256이_아닌_알고리즘으로_서명한_토큰이면_인증에_실패한다() throws JOSEException {
		SignedJWT hs256 = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), validClaims().build());
		hs256.sign(new MACSigner(googleKey.toRSAPublicKey().getEncoded()));

		assertInvalidCredentials(hs256.serialize());
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {" ", "not-a-token", "a.b.c"})
	void 토큰_형식이_아닌_값이면_인증에_실패한다(String token) {
		assertInvalidCredentials(token);
	}

	@Test
	void 정상_토큰을_여러_번_검증해도_공개키는_한_번만_요청한다() throws JOSEException {
		for (int count = 0; count < 5; count++) {
			verifier.verify(validToken(), NONCE);
		}

		assertThat(keyRequestCount).hasValue(1);
	}

	@Test
	void Google이_공개키를_교체하면_새_키로_서명한_토큰을_검증할_수_있다() throws JOSEException {
		verifier.verify(validToken(), NONCE);
		RSAKey rotatedKey = new RSAKeyGenerator(2048).keyID("rotated-key").generate();
		servedKey = rotatedKey;

		String token = sign(rotatedKey, "rotated-key", validClaims().build());

		assertThat(verifier.verify(token, NONCE).subject()).isEqualTo(SUBJECT);
	}

	@Test
	void 키_번호를_바꾼_위조_토큰을_반복해도_공개키_요청이_계속_늘지_않고_정상_토큰은_검증된다() throws JOSEException {
		verifier.verify(validToken(), NONCE);

		for (int count = 0; count < 20; count++) {
			String forged = sign(attackerKey, "unknown-key-" + count, validClaims().build());
			assertThatThrownBy(() -> verifier.verify(forged, NONCE)).isInstanceOf(BusinessException.class);
		}

		assertThat(keyRequestCount.get()).isLessThanOrEqualTo(2);
		assertThatCode(() -> verifier.verify(validToken(), NONCE)).doesNotThrowAnyException();
	}

	@Test
	void 공개키_서버가_오류를_반환하면_소셜_서버_장애로_구분한다() throws JOSEException {
		responseStatus = 500;

		// 반복하면 요청 횟수 제한에 걸리지만, 장애가 토큰 오류로 바뀌어 보이면 안 된다.
		for (int count = 0; count < 4; count++) {
			assertProviderUnavailable(verifier, validToken());
		}
	}

	@Test
	void 캐시가_만료된_뒤_공개키_서버에_장애가_나면_소셜_서버_장애로_구분한다() throws Exception {
		Duration cacheTtl = Duration.ofMillis(200);
		GoogleTokenVerifier shortCacheVerifier =
				createVerifier(keyServer.getAddress().getPort(), cacheTtl, Duration.ofMillis(50));
		shortCacheVerifier.verify(validToken(), NONCE);
		responseStatus = 500;
		Thread.sleep(cacheTtl.multipliedBy(2));

		assertProviderUnavailable(shortCacheVerifier, validToken());
	}

	@Test
	void Google이_공개키를_교체한_뒤_서버에_장애가_나면_새_키로_서명한_토큰을_인증_실패로_처리하지_않는다() throws JOSEException {
		verifier.verify(validToken(), NONCE);
		RSAKey rotatedKey = new RSAKeyGenerator(2048).keyID("rotated-key").generate();
		responseStatus = 500;

		assertProviderUnavailable(verifier, sign(rotatedKey, "rotated-key", validClaims().build()));
	}

	@Test
	@Timeout(10)
	void 공개키_서버가_응답하지_않으면_제한_시간_안에_소셜_서버_장애로_응답한다() throws Exception {
		try (ServerSocket silentServer = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
			GoogleTokenVerifier silentVerifier = createVerifier(silentServer.getLocalPort(), KEY_CACHE_TTL, KEY_REQUEST_INTERVAL);
			Instant start = Instant.now();

			assertProviderUnavailable(silentVerifier, validToken());

			assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofSeconds(5));
		}
	}

	@Test
	void 클라이언트_ID를_쉼표로_나눠_설정하면_컨텍스트가_시작되고_JwtDecoder_Bean은_추가되지_않는다() {
		contextRunner.withPropertyValues("auth.google.client-ids=" + CLIENT_ID + ", " + OTHER_CLIENT_ID)
				.run(context -> {
					assertThat(context).hasNotFailed();
					assertThat(context).hasSingleBean(GoogleTokenVerifier.class);
					assertThat(context).doesNotHaveBean(JwtDecoder.class);
				});
	}

	@ParameterizedTest
	@ValueSource(strings = {"", " ", "test-web-client-id,,test-other-client-id"})
	void 클라이언트_ID가_비어_있으면_컨텍스트_시작에_실패한다(String clientIds) {
		contextRunner.withPropertyValues("auth.google.client-ids=" + clientIds)
				.run(context -> {
					assertThat(context).hasFailed();
					assertThat(context.getStartupFailure())
							.hasRootCauseMessage("GOOGLE_CLIENT_IDS에 Google 클라이언트 ID를 설정해야 합니다.");
				});
	}

	@Test
	void 클라이언트_ID를_설정하지_않으면_컨텍스트_시작에_실패한다() {
		contextRunner.run(context -> assertThat(context).hasFailed());
	}

	private void assertInvalidCredentials(String token) {
		assertThatThrownBy(() -> verifier.verify(token, NONCE))
				.isInstanceOfSatisfying(BusinessException.class, exception ->
						assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS));
	}

	private static void assertProviderUnavailable(GoogleTokenVerifier target, String token) {
		assertThatThrownBy(() -> target.verify(token, NONCE))
				.isInstanceOfSatisfying(BusinessException.class, exception ->
						assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.SOCIAL_LOGIN_SERVER_ERROR));
	}

	private static String validToken() throws JOSEException {
		return token(claims -> { });
	}

	private static String token(Consumer<JWTClaimsSet.Builder> customizer) throws JOSEException {
		JWTClaimsSet.Builder claims = validClaims();
		customizer.accept(claims);
		return sign(googleKey, "google-key", claims.build());
	}

	private static JWTClaimsSet.Builder validClaims() {
		return new JWTClaimsSet.Builder()
				.issuer("https://accounts.google.com")
				.audience(CLIENT_ID)
				.subject(SUBJECT)
				.claim("nonce", NONCE)
				.claim("email", EMAIL)
				.claim("email_verified", true)
				.issueTime(secondsFromNow(-300))
				.expirationTime(secondsFromNow(3300));
	}

	private static String sign(RSAKey key, String keyId, JWTClaimsSet claims) throws JOSEException {
		SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(keyId).build(), claims);
		jwt.sign(new RSASSASigner(key));
		return jwt.serialize();
	}

	private static Date secondsFromNow(long seconds) {
		return Date.from(Instant.now().plusSeconds(seconds));
	}

	private static GoogleTokenVerifier createVerifier(
			int port, Duration keyCacheTtl, Duration keyRequestInterval
	) throws URISyntaxException {
		return new GoogleTokenVerifier(
				List.of(CLIENT_ID, OTHER_CLIENT_ID), keyUri(port), keyCacheTtl, keyRequestInterval
		);
	}

	private static String keyUri(int port) throws URISyntaxException {
		String host = InetAddress.getLoopbackAddress().getHostAddress();
		return new URI("http", null, host, port, "/certs", null, null).toString();
	}
}
