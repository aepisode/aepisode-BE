package org.sopt.aepisode.auth.infrastructure.apple;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.text.ParseException;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class AppleClientSecretGeneratorTest {

	private static final String CLIENT_ID = "org.sopt.aepisode.test";
	private static final String TEAM_ID = "test-team-id";
	private static final String KEY_ID = "test-key-id";

	private static KeyPair keyPair;

	@BeforeAll
	static void generateKey() throws GeneralSecurityException {
		keyPair = generateEcKeyPair("secp256r1");
	}

	@Test
	void Client_Secret은_ES256으로_서명하고_필수_Header와_Claim을_포함한다() throws ParseException, JOSEException {
		AppleClientSecretGenerator generator = createGenerator(toPem(keyPair.getPrivate()));
		Instant before = Instant.now().truncatedTo(ChronoUnit.SECONDS);

		SignedJWT jwt = SignedJWT.parse(generator.generate());
		Instant after = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		JWTClaimsSet claims = jwt.getJWTClaimsSet();

		assertThat(jwt.getHeader().getAlgorithm()).isEqualTo(JWSAlgorithm.ES256);
		assertThat(jwt.getHeader().getKeyID()).isEqualTo(KEY_ID);
		assertThat(claims.getIssuer()).isEqualTo(TEAM_ID);
		assertThat(claims.getSubject()).isEqualTo(CLIENT_ID);
		assertThat(claims.getAudience()).containsExactly("https://appleid.apple.com");
		assertThat(claims.getIssueTime().toInstant()).isBetween(before, after);
		assertThat(Duration.between(claims.getIssueTime().toInstant(), claims.getExpirationTime().toInstant()))
				.isEqualTo(Duration.ofMinutes(5));
		assertThat(jwt.verify(new ECDSAVerifier((ECPublicKey) keyPair.getPublic()))).isTrue();
	}

	@Test
	void 줄바꿈이_이스케이프된_개인_키로도_Client_Secret을_생성할_수_있다() throws ParseException, JOSEException {
		String privateKey = toPem(keyPair.getPrivate()).replace("\n", "\\n");

		SignedJWT jwt = SignedJWT.parse(createGenerator(privateKey).generate());

		assertThat(jwt.verify(new ECDSAVerifier((ECPublicKey) keyPair.getPublic()))).isTrue();
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {" ", "invalid-key", "-----BEGIN PRIVATE KEY-----\\ninvalid\\n-----END PRIVATE KEY-----"})
	void 개인_키가_누락되거나_형식이_잘못되면_생성기를_초기화할_수_없다(String privateKey) {
		assertThatThrownBy(() -> createGenerator(privateKey))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("APPLE_PRIVATE_KEY");
	}

	@Test
	void P_256이_아닌_EC_개인_키로는_생성기를_초기화할_수_없다() throws GeneralSecurityException {
		String privateKey = toPem(generateEcKeyPair("secp384r1").getPrivate());

		assertThatThrownBy(() -> createGenerator(privateKey))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("APPLE_PRIVATE_KEY");
	}

	@Test
	void RSA_개인_키로는_생성기를_초기화할_수_없다() throws GeneralSecurityException {
		KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
		generator.initialize(2048);
		String privateKey = toPem(generator.generateKeyPair().getPrivate());

		assertThatThrownBy(() -> createGenerator(privateKey))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("APPLE_PRIVATE_KEY");
	}

	private AppleClientSecretGenerator createGenerator(String privateKey) {
		return new AppleClientSecretGenerator(CLIENT_ID, TEAM_ID, KEY_ID, privateKey);
	}

	private static KeyPair generateEcKeyPair(String curve) throws GeneralSecurityException {
		KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
		generator.initialize(new ECGenParameterSpec(curve));
		return generator.generateKeyPair();
	}

	private static String toPem(PrivateKey privateKey) {
		return "-----BEGIN PRIVATE KEY-----\n"
				+ Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(privateKey.getEncoded())
				+ "\n-----END PRIVATE KEY-----";
	}
}
