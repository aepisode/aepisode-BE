package org.sopt.aepisode.auth.infrastructure.apple;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSObject;
import com.nimbusds.jose.Payload;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.util.Resource;
import com.nimbusds.jose.util.ResourceRetriever;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.sopt.aepisode.auth.domain.SocialProvider;
import org.sopt.aepisode.auth.domain.VerifiedSocialUser;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.auth.service.SocialTokenVerifier;
import org.sopt.aepisode.global.exception.BusinessException;

class AppleIdentityTokenVerifierTest {

	private static final String ISSUER = "https://appleid.apple.com";
	private static final String JWK_SET_URI = ISSUER + "/auth/keys";
	private static final String CLIENT_ID = "org.sopt.aepisode.test";
	private static final String SUBJECT = "apple-user-id";
	private static final String NONCE = "A".repeat(43);
	private static final Duration KEY_CACHE_TTL = Duration.ofHours(1);
	private static final Duration KEY_REQUEST_INTERVAL = Duration.ofSeconds(30);

	private static RSAKey signingKey;
	private static RSAKey otherKey;

	private final Deque<ResourceRetriever> expectedKeyResponses = new ArrayDeque<>();
	private final ResourceRetriever resourceRetriever = url -> {
		assertThat(url.toString()).isEqualTo(JWK_SET_URI);
		assertThat(expectedKeyResponses).isNotEmpty();
		return expectedKeyResponses.removeFirst().retrieveResource(url);
	};
	private SocialTokenVerifier verifier = createVerifier(KEY_CACHE_TTL, KEY_REQUEST_INTERVAL);

	@BeforeAll
	static void generateKeys() throws JOSEException {
		signingKey = generateKey("apple-key");
		otherKey = generateKey("other-key");
	}

	@AfterEach
	void verifyRequests() {
		assertThat(expectedKeyResponses).isEmpty();
	}

	@Test
	void Apple_검증기는_APPLE_제공자를_반환한다() {
		assertThat(verifier.provider()).isEqualTo(SocialProvider.APPLE);
	}

	@Test
	void 유효한_Identity_Token을_검증하면_Apple_사용자_정보가_반환된다() throws JOSEException {
		expectPublicKey(signingKey);

		VerifiedSocialUser user = verifier.verify(sign(validClaims().build()), NONCE);

		assertThat(user).isEqualTo(new VerifiedSocialUser(SocialProvider.APPLE, SUBJECT));
	}

	@ParameterizedTest
	@ValueSource(strings = {"parent@example.com", "test@privaterelay.appleid.com"})
	void 확인된_일반_이메일과_가려진_이메일을_그대로_반환한다(String email) throws JOSEException {
		expectPublicKey(signingKey);
		String booleanToken = sign(validClaims().claim("email", email).claim("email_verified", true).build());
		String stringToken = sign(validClaims().claim("email", email).claim("email_verified", "true").build());

		assertThat(verifier.verify(booleanToken, NONCE))
				.isEqualTo(new VerifiedSocialUser(SocialProvider.APPLE, SUBJECT, email));
		assertThat(verifier.verify(stringToken, NONCE))
				.isEqualTo(new VerifiedSocialUser(SocialProvider.APPLE, SUBJECT, email));
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {"false", "TRUE", " true ", "unknown"})
	void 이메일_확인_정보가_없거나_유효하지_않으면_이메일만_제외한다(String emailVerified) throws JOSEException {
		expectPublicKey(signingKey);
		String token = sign(validClaims()
				.claim("email", "parent@example.com")
				.claim("email_verified", emailVerified)
				.build());

		assertThat(verifier.verify(token, NONCE)).isEqualTo(new VerifiedSocialUser(SocialProvider.APPLE, SUBJECT));
	}

	@Test
	void 이메일_확인_정보가_false이거나_지원하지_않는_자료형이면_이메일만_제외한다() throws JOSEException {
		expectPublicKey(signingKey);
		String booleanToken = sign(validClaims()
				.claim("email", "parent@example.com").claim("email_verified", false).build());
		String numberToken = sign(validClaims()
				.claim("email", "parent@example.com").claim("email_verified", 1).build());

		assertThat(verifier.verify(booleanToken, NONCE))
				.isEqualTo(new VerifiedSocialUser(SocialProvider.APPLE, SUBJECT));
		assertThat(verifier.verify(numberToken, NONCE))
				.isEqualTo(new VerifiedSocialUser(SocialProvider.APPLE, SUBJECT));
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {" "})
	void 이메일이_없거나_공백이어도_사용자_식별자로_검증에_성공한다(String email) throws JOSEException {
		expectPublicKey(signingKey);
		String token = sign(validClaims().claim("email", email).claim("email_verified", true).build());

		assertThat(verifier.verify(token, NONCE)).isEqualTo(new VerifiedSocialUser(SocialProvider.APPLE, SUBJECT, null));
	}

	@Test
	void 이메일이_문자열이_아닌_Token은_검증에_실패한다() throws JOSEException {
		expectPublicKey(signingKey);

		assertInvalidToken(sign(validClaims().claim("email", 123L).claim("email_verified", true).build()), NONCE);
	}

	@Test
	void 동일한_공개키로_서명한_Token을_검증하면_캐시된_공개키를_사용한다() throws JOSEException {
		expectPublicKey(signingKey);

		verifier.verify(sign(validClaims().build()), NONCE);
		verifier.verify(sign(validClaims().subject("another-user").build()), NONCE);
	}

	@Test
	void Apple_공개키가_교체되면_새로운_kid에_해당하는_공개키를_조회한다() throws JOSEException {
		expectPublicKey(signingKey);
		expectPublicKey(otherKey);

		verifier.verify(sign(validClaims().build()), NONCE);
		String rotatedToken = sign(validClaims().build(), otherKey, otherKey.getKeyID(), JWSAlgorithm.RS256);

		assertThat(verifier.verify(rotatedToken, NONCE)).isEqualTo(new VerifiedSocialUser(SocialProvider.APPLE, SUBJECT));
	}

	@Test
	void 다른_개인키로_서명한_Token은_검증에_실패한다() throws JOSEException {
		expectPublicKey(signingKey);
		String forgedToken = sign(validClaims().build(), otherKey, signingKey.getKeyID(), JWSAlgorithm.RS256);

		assertInvalidToken(forgedToken, NONCE);
	}

	@Test
	void 조회한_공개키에_일치하는_kid가_없으면_검증에_실패한다() throws JOSEException {
		expectPublicKey(signingKey);
		expectPublicKey(signingKey);
		verifier.verify(sign(validClaims().build()), NONCE);
		String unknownKeyToken = sign(validClaims().build(), otherKey, otherKey.getKeyID(), JWSAlgorithm.RS256);

		assertInvalidToken(unknownKeyToken, NONCE);
	}

	@Test
	void 알_수_없는_kid로_반복_요청해도_공개키_갱신이_제한되고_기존_정상_Token은_검증된다() throws JOSEException {
		expectPublicKey(signingKey);
		expectPublicKey(signingKey);
		String validToken = sign(validClaims().build());
		verifier.verify(validToken, NONCE);

		assertInvalidToken(sign(validClaims().build(), otherKey, "unknown-key", JWSAlgorithm.RS256), NONCE);
		for (int count = 0; count < 5; count++) {
			String token = sign(validClaims().build(), otherKey, "unknown-key-" + count, JWSAlgorithm.RS256);
			assertUnavailable(token);
		}

		assertThat(verifier.verify(validToken, NONCE)).isEqualTo(new VerifiedSocialUser(SocialProvider.APPLE, SUBJECT));
	}

	@Test
	void 공개키_조회_제한_시간이_지나면_교체된_공개키를_조회할_수_있다() throws JOSEException, InterruptedException {
		Duration requestInterval = Duration.ofMillis(50);
		verifier = createVerifier(KEY_CACHE_TTL, requestInterval);
		expectPublicKey(signingKey);
		expectPublicKey(signingKey);
		expectPublicKey(otherKey);

		verifier.verify(sign(validClaims().build()), NONCE);
		assertInvalidToken(sign(validClaims().build(), otherKey, "unknown-key", JWSAlgorithm.RS256), NONCE);
		Thread.sleep(requestInterval.plusMillis(50));

		String rotatedToken = sign(validClaims().build(), otherKey, otherKey.getKeyID(), JWSAlgorithm.RS256);
		assertThat(verifier.verify(rotatedToken, NONCE)).isEqualTo(new VerifiedSocialUser(SocialProvider.APPLE, SUBJECT));
	}

	@Test
	void 공개키_캐시가_만료되고_Apple_조회가_실패하면_만료된_키로_인증하지_않는다() throws JOSEException, InterruptedException {
		Duration cacheTtl = Duration.ofMillis(100);
		verifier = createVerifier(cacheTtl, Duration.ofMillis(10));
		expectPublicKey(signingKey);
		expectKeyFailure(new IOException("Apple public key is unavailable"));
		String token = sign(validClaims().build());

		verifier.verify(token, NONCE);
		Thread.sleep(cacheTtl.plusMillis(50));

		assertUnavailable(token);
	}

	@Test
	void kid가_누락된_Token은_검증에_실패한다() throws JOSEException {
		String token = sign(validClaims().build(), signingKey, null, JWSAlgorithm.RS256);

		assertInvalidToken(token, NONCE);
	}

	@Test
	void RS256이_아닌_알고리즘으로_서명한_Token은_검증에_실패한다() throws JOSEException {
		String token = sign(validClaims().build(), signingKey, signingKey.getKeyID(), JWSAlgorithm.RS384);

		assertInvalidToken(token, NONCE);
	}

	@Test
	void 서명하지_않은_Token은_검증에_실패한다() {
		assertInvalidToken(new PlainJWT(validClaims().build()).serialize(), NONCE);
	}

	@Test
	void 서명이_변조된_Token은_검증에_실패한다() throws JOSEException {
		expectPublicKey(signingKey);
		String token = sign(validClaims().build());
		String tamperedToken = token.substring(0, token.lastIndexOf('.') + 1) + "AA";

		assertInvalidToken(tamperedToken, NONCE);
	}

	@Test
	void 발급자가_Apple이_아니면_검증에_실패한다() throws JOSEException {
		expectPublicKey(signingKey);

		assertInvalidToken(sign(validClaims().issuer("https://other.example").build()), NONCE);
	}

	@Test
	void 다른_애플리케이션에_발급된_Token은_검증에_실패한다() throws JOSEException {
		expectPublicKey(signingKey);

		assertInvalidToken(sign(validClaims().audience("other-app").build()), NONCE);
	}

	@ParameterizedTest
	@ValueSource(strings = {"other-app", CLIENT_ID})
	void 우리_Client_ID가_포함되어도_Audience가_여러_개인_Token은_검증에_실패한다(String additionalAudience) throws JOSEException {
		expectPublicKey(signingKey);

		assertInvalidToken(sign(validClaims().audience(List.of(CLIENT_ID, additionalAudience)).build()), NONCE);
	}

	@Test
	void Audience가_빈_목록인_Token은_검증에_실패한다() throws JOSEException {
		expectPublicKey(signingKey);

		Map<String, Object> claims = validClaims().build().toJSONObject();
		claims.put("aud", List.of());
		JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(signingKey.getKeyID()).build();
		JWSObject token = new JWSObject(header, new Payload(claims));
		token.sign(new RSASSASigner(signingKey));

		assertInvalidToken(token.serialize(), NONCE);
	}

	@Test
	void 허용_시간_오차를_넘겨_만료된_Token은_검증에_실패한다() throws JOSEException {
		expectPublicKey(signingKey);
		Instant now = Instant.now();
		String token = sign(validClaims()
				.issueTime(Date.from(now.minusSeconds(600)))
				.expirationTime(Date.from(now.minusSeconds(120)))
				.build());

		assertInvalidToken(token, NONCE);
	}

	@Test
	void 발급_후_60초가_지나도_만료되지_않은_Token은_검증에_성공한다() throws JOSEException {
		expectPublicKey(signingKey);
		String token = sign(validClaims().issueTime(Date.from(Instant.now().minusSeconds(600))).build());

		assertThat(verifier.verify(token, NONCE)).isEqualTo(new VerifiedSocialUser(SocialProvider.APPLE, SUBJECT));
	}

	@Test
	void 허용_시간_오차를_넘겨_발급_시각이_미래인_Token은_검증에_실패한다() throws JOSEException {
		expectPublicKey(signingKey);
		String token = sign(validClaims().issueTime(Date.from(Instant.now().plusSeconds(120))).build());

		assertInvalidToken(token, NONCE);
	}

	@ParameterizedTest
	@ValueSource(strings = {"iss", "aud", "iat", "exp", "nonce"})
	void 필수_Claim이_누락된_Token은_검증에_실패한다(String claimName) throws JOSEException {
		expectPublicKey(signingKey);

		assertInvalidToken(sign(validClaims().claim(claimName, null).build()), NONCE);
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {" "})
	void 사용자_식별자가_없거나_공백인_Token은_검증에_실패한다(String subject) throws JOSEException {
		assertInvalidToken(sign(validClaims().subject(subject).build()), NONCE);
	}

	@Test
	void 사용자_식별자가_문자열이_아닌_Token은_검증에_실패한다() throws JOSEException {
		assertInvalidToken(sign(validClaims().claim("sub", 123L).build()), NONCE);
	}

	@Test
	void Nonce가_일치하지_않는_Token은_검증에_실패한다() throws JOSEException {
		expectPublicKey(signingKey);

		assertInvalidToken(sign(validClaims().build()), "B".repeat(43));
	}

	@Test
	void Nonce가_문자열이_아닌_Token은_검증에_실패한다() throws JOSEException {
		expectPublicKey(signingKey);

		assertInvalidToken(sign(validClaims().claim("nonce", 123L).build()), NONCE);
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {" ", "invalid-token"})
	void Identity_Token이_없거나_형식이_잘못되면_검증에_실패한다(String token) {
		assertInvalidToken(token, NONCE);
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {" "})
	void 검증할_Nonce가_없으면_검증에_실패한다(String nonce) throws JOSEException {
		assertInvalidToken(sign(validClaims().build()), nonce);
	}

	@Test
	void Apple_공개키_조회에_실패하면_인증_서비스_이용_불가_예외가_발생한다() throws JOSEException {
		expectKeyFailure(new IOException("Apple public key is unavailable"));

		assertUnavailable(sign(validClaims().build()));
	}

	@Test
	void Apple_공개키_조회_장애_중_반복_요청도_외부_호출이_제한되고_서비스_이용_불가로_응답한다() throws JOSEException {
		expectKeyFailure(new IOException("Apple public key is unavailable"));
		expectKeyFailure(new IOException("Apple public key is unavailable"));
		String token = sign(validClaims().build());

		for (int count = 0; count < 5; count++) {
			assertUnavailable(token);
		}
	}

	@Test
	void Apple_공개키_조회_시간을_초과하면_인증_서비스_이용_불가_예외가_발생한다() throws JOSEException {
		expectKeyFailure(new SocketTimeoutException());

		assertUnavailable(sign(validClaims().build()));
	}

	@Test
	void Apple_공개키_응답_형식이_잘못되면_인증_서비스_이용_불가_예외가_발생한다() throws JOSEException {
		expectedKeyResponses.addLast(url -> new Resource("invalid-jwk-set", "application/json"));

		assertUnavailable(sign(validClaims().build()));
	}

	private static RSAKey generateKey(String keyId) throws JOSEException {
		return new RSAKeyGenerator(2048)
				.keyID(keyId)
				.keyUse(KeyUse.SIGNATURE)
				.algorithm(JWSAlgorithm.RS256)
				.generate();
	}

	private JWTClaimsSet.Builder validClaims() {
		Instant now = Instant.now();
		return new JWTClaimsSet.Builder()
				.issuer(ISSUER)
				.audience(CLIENT_ID)
				.subject(SUBJECT)
				.issueTime(Date.from(now))
				.expirationTime(Date.from(now.plusSeconds(300)))
				.claim("nonce", NONCE);
	}

	private String sign(JWTClaimsSet claims) throws JOSEException {
		return sign(claims, signingKey, signingKey.getKeyID(), JWSAlgorithm.RS256);
	}

	private String sign(JWTClaimsSet claims, RSAKey key, String keyId, JWSAlgorithm algorithm) throws JOSEException {
		JWSHeader header = new JWSHeader.Builder(algorithm).keyID(keyId).build();
		SignedJWT jwt = new SignedJWT(header, claims);
		jwt.sign(new RSASSASigner(key));
		return jwt.serialize();
	}

	private void expectPublicKey(RSAKey key) {
		expectedKeyResponses.addLast(url -> new Resource(new JWKSet(key.toPublicJWK()).toString(), "application/json"));
	}

	private void expectKeyFailure(IOException exception) {
		expectedKeyResponses.addLast(url -> {
			throw exception;
		});
	}

	private SocialTokenVerifier createVerifier(Duration cacheTtl, Duration requestInterval) {
		return new AppleIdentityTokenVerifier(CLIENT_ID, resourceRetriever, cacheTtl, requestInterval);
	}

	private void assertInvalidToken(String token, String nonce) {
		assertThatThrownBy(() -> verifier.verify(token, nonce))
				.isInstanceOfSatisfying(BusinessException.class, exception ->
						assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS)
				);
	}

	private void assertUnavailable(String token) {
		assertThatThrownBy(() -> verifier.verify(token, NONCE))
				.isInstanceOfSatisfying(BusinessException.class, exception ->
						assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.SOCIAL_LOGIN_SERVER_ERROR)
				);
	}
}
