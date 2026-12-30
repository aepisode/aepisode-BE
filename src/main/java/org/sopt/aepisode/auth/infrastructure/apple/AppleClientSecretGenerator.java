package org.sopt.aepisode.auth.infrastructure.apple;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.interfaces.ECPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;

public class AppleClientSecretGenerator {

	private static final String AUDIENCE = "https://appleid.apple.com";
	private static final Duration EXPIRATION = Duration.ofMinutes(5);
	private static final String PRIVATE_KEY_HEADER = "-----BEGIN PRIVATE KEY-----";
	private static final String PRIVATE_KEY_FOOTER = "-----END PRIVATE KEY-----";
	private static final String INVALID_PRIVATE_KEY_MESSAGE = "APPLE_PRIVATE_KEY는 유효한 P-256 PKCS#8 개인 키여야 합니다.";

	private final String clientId;
	private final String teamId;
	private final JWSHeader header;
	private final ECDSASigner signer;

	public AppleClientSecretGenerator(String clientId, String teamId, String keyId, String privateKey) {
		this.clientId = clientId;
		this.teamId = teamId;
		this.header = new JWSHeader.Builder(JWSAlgorithm.ES256).keyID(keyId).build();
		this.signer = loadSigner(privateKey);
	}

	public String generate() {
		Instant issuedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		JWTClaimsSet claims = new JWTClaimsSet.Builder()
				.issuer(teamId)
				.subject(clientId)
				.audience(AUDIENCE)
				.issueTime(Date.from(issuedAt))
				.expirationTime(Date.from(issuedAt.plus(EXPIRATION)))
				.build();
		SignedJWT jwt = new SignedJWT(header, claims);
		try {
			jwt.sign(signer);
			return jwt.serialize();
		} catch (JOSEException exception) {
			throw new IllegalStateException("Apple Client Secret 서명에 실패했습니다.", exception);
		}
	}

	private ECDSASigner loadSigner(String privateKey) {
		if (privateKey == null) {
			throw new IllegalArgumentException(INVALID_PRIVATE_KEY_MESSAGE);
		}
		String pem = privateKey.replace("\\r\\n", "\n").replace("\\n", "\n").strip();
		if (!pem.startsWith(PRIVATE_KEY_HEADER) || !pem.endsWith(PRIVATE_KEY_FOOTER)) {
			throw new IllegalArgumentException(INVALID_PRIVATE_KEY_MESSAGE);
		}

		try {
			String encodedKey = pem.substring(PRIVATE_KEY_HEADER.length(), pem.length() - PRIVATE_KEY_FOOTER.length())
					.replaceAll("\\s+", "");
			byte[] keyBytes = Base64.getDecoder().decode(encodedKey);
			PrivateKey key = KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(keyBytes));
			if (!(key instanceof ECPrivateKey ecKey) || !Curve.P_256.equals(Curve.forECParameterSpec(ecKey.getParams()))) {
				throw new IllegalArgumentException(INVALID_PRIVATE_KEY_MESSAGE);
			}
			return new ECDSASigner(ecKey);
		} catch (GeneralSecurityException | JOSEException | IllegalArgumentException exception) {
			// 키 파싱 실패의 상세 원인을 그대로 전달하지 않아 설정한 개인 키가 로그에 노출되지 않게 한다.
			throw new IllegalArgumentException(INVALID_PRIVATE_KEY_MESSAGE);
		}
	}
}
