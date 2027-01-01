package org.sopt.aepisode.auth.infrastructure.google;

import static org.hamcrest.Matchers.blankOrNullString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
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
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class GoogleLoginIntegrationTest {

	private static final String CLIENT_ID = "test-web-client-id";

	private static RSAKey googleKey;
	private static HttpServer keyServer;

	@TestBean
	private GoogleTokenVerifier googleTokenVerifier;

	@Autowired
	private MockMvc mockMvc;

	// 실제 Google 대신 테스트용 공개키 서버를 바라보는 검증기로 바꾼다.
	static GoogleTokenVerifier googleTokenVerifier() throws IOException, JOSEException, URISyntaxException {
		googleKey = new RSAKeyGenerator(2048).keyID("google-key").generate();
		keyServer = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		keyServer.createContext("/certs", exchange -> {
			byte[] body = new JWKSet(googleKey.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(200, body.length);
			exchange.getResponseBody().write(body);
			exchange.close();
		});
		keyServer.start();
		String host = InetAddress.getLoopbackAddress().getHostAddress();
		String keyUri = new URI("http", null, host, keyServer.getAddress().getPort(), "/certs", null, null).toString();
		return new GoogleTokenVerifier(List.of(CLIENT_ID), keyUri, Duration.ofHours(1), Duration.ofSeconds(30));
	}

	@AfterAll
	static void stopKeyServer() {
		keyServer.stop(0);
	}

	@Test
	void 발급받은_nonce와_Google_토큰으로_로그인하면_처음에는_가입하고_다음에는_같은_회원으로_로그인한다() throws Exception {
		String subject = UUID.randomUUID().toString();
		String firstNonce = issueNonce();
		String secondNonce = issueNonce();

		login(googleToken(subject, firstNonce), firstNonce)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.accessToken").value(not(blankOrNullString())))
				.andExpect(jsonPath("$.data.refreshToken").value(not(blankOrNullString())))
				.andExpect(jsonPath("$.data.isNewUser").value(true));
		login(googleToken(subject, secondNonce), secondNonce)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.isNewUser").value(false));
	}

	@Test
	void 로그인에_사용한_토큰과_nonce를_다시_보내면_인증에_실패한다() throws Exception {
		String nonce = issueNonce();
		String token = googleToken(UUID.randomUUID().toString(), nonce);
		login(token, nonce).andExpect(status().isOk());

		login(token, nonce)
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error.code").value("AUTH_401_004"));
	}

	@Test
	void 가로챈_토큰을_새로_발급받은_nonce와_보내면_인증에_실패한다() throws Exception {
		String token = googleToken(UUID.randomUUID().toString(), issueNonce());

		login(token, issueNonce())
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error.code").value("AUTH_401_004"));
	}

	private String issueNonce() throws Exception {
		String response = mockMvc.perform(post("/api/v1/auth/social/nonce")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"provider\":\"GOOGLE\"}"))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		return JsonPath.read(response, "$.data.nonce");
	}

	private ResultActions login(String token, String nonce) throws Exception {
		return mockMvc.perform(post("/api/v1/auth/social/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"provider":"GOOGLE","identityToken":"%s","nonce":"%s"}
						""".formatted(token, nonce)));
	}

	private static String googleToken(String subject, String nonce) throws JOSEException {
		SignedJWT jwt = new SignedJWT(
				new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(googleKey.getKeyID()).build(),
				new JWTClaimsSet.Builder()
						.issuer("https://accounts.google.com")
						.audience(CLIENT_ID)
						.subject(subject)
						.claim("nonce", nonce)
						.expirationTime(Date.from(Instant.now().plusSeconds(3600)))
						.build()
		);
		jwt.sign(new RSASSASigner(googleKey));
		return jwt.serialize();
	}
}
