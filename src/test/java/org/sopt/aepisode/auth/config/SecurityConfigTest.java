package org.sopt.aepisode.auth.config;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.sopt.aepisode.auth.domain.AuthSession;
import org.sopt.aepisode.auth.repository.AuthSessionRepository;
import org.sopt.aepisode.auth.repository.RefreshTokenRepository;
import org.sopt.aepisode.auth.service.AccessTokenService;
import org.sopt.aepisode.auth.service.AuthSessionService;
import org.sopt.aepisode.auth.service.AuthenticatedUserService;
import org.sopt.aepisode.auth.service.NonceService;
import org.sopt.aepisode.auth.service.RefreshTokenService;
import org.sopt.aepisode.guardian.service.GuardianService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(controllers = SecurityConfigTest.ProbeController.class)
@Import({
		SecurityConfig.class,
		JwtConfig.class,
		AccessTokenService.class,
		AuthSessionService.class,
		AuthenticatedUserService.class,
		RefreshTokenService.class,
		SecurityConfigTest.ProbeController.class
})
@ActiveProfiles("test")
class SecurityConfigTest {

	private static final Long GUARDIAN_ID = 123L;
	private static final UUID SESSION_ID = UUID.randomUUID();

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JwtEncoder jwtEncoder;

	@Autowired
	private AccessTokenService accessTokenService;

	@MockitoBean
	private AuthSessionRepository authSessionRepository;

	@MockitoBean
	private RefreshTokenRepository refreshTokenRepository;

	@MockitoBean
	private GuardianService guardianService;

	@MockitoBean
	private NonceService nonceService;

	@DynamicPropertySource
	static void registerJwtSecret(DynamicPropertyRegistry registry) {
		byte[] key = new byte[32];
		new SecureRandom().nextBytes(key);
		String secret = Base64.getEncoder().encodeToString(key);
		registry.add("jwt.secret", () -> secret);
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"/actuator/health",
			"/swagger-ui.html",
			"/swagger-ui/index.html",
			"/v3/api-docs",
			"/v3/api-docs/swagger-config",
			"/v3/api-docs.yaml"
	})
	void 공개_조회_경로를_요청하면_인증_없이_접근할_수_있다(String path) throws Exception {
		mockMvc.perform(get(path))
				.andExpect(status().isOk())
				.andExpect(result -> assertNull(result.getRequest().getSession(false)));
		mockMvc.perform(head(path)).andExpect(status().isOk());
		verifyNoInteractions(authSessionRepository);
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"/api/security-probe",
			"/actuator/env",
			"/login",
			"/logout",
			"/error"
	})
	void 보호된_경로를_인증_없이_요청하면_차단된다(String path) throws Exception {
		mockMvc.perform(get(path))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
				.andExpect(header().doesNotExist(HttpHeaders.LOCATION))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(jsonPath("$.error.code").value("AUTH_401_002"))
				.andExpect(jsonPath("$.error.message").value("토큰이 필요합니다."))
				.andExpect(jsonPath("$.error.errorMessage").value(nullValue()))
				.andExpect(result -> assertNull(result.getRequest().getSession(false)));
	}

	@Test
	void 인증_없이_쓰기_요청을_하면_세션이_생성되지_않고_요청이_차단된다() throws Exception {
		mockMvc.perform(post("/api/security-probe"))
				.andExpect(status().isUnauthorized())
				.andExpect(result -> assertNull(result.getRequest().getSession(false)));
	}

	@Test
	void 공개_조회_경로에_인증_없이_쓰기_요청을_하면_차단된다() throws Exception {
		mockMvc.perform(post("/actuator/health"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void HTTP_Basic_인증_정보로_보호된_경로를_요청하면_차단된다() throws Exception {
		mockMvc.perform(get("/api/security-probe").with(httpBasic("test", "test")))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
				.andExpect(jsonPath("$.error.code").value("AUTH_401_002"));
	}

	@ParameterizedTest
	@ValueSource(strings = {"Bearer test-token", "Bearer", "Bearer invalid token"})
	void 유효하지_않은_Bearer_인증_정보로_보호된_경로를_요청하면_차단된다(String authorization) throws Exception {
		mockMvc.perform(get("/api/security-probe").header(HttpHeaders.AUTHORIZATION, authorization))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(jsonPath("$.error.code").value("AUTH_401_001"))
				.andExpect(jsonPath("$.error.message").value("유효하지 않은 토큰입니다."))
				.andExpect(jsonPath("$.error.errorMessage").value(nullValue()));
		verifyNoInteractions(authSessionRepository);
	}

	@Test
	void 유효한_Bearer_Access_Token으로_요청하면_인증된_사용자를_조회할_수_있다() throws Exception {
		stubActiveSession();
		String token = accessTokenService.issueAccessToken(GUARDIAN_ID, SESSION_ID);

		mockMvc.perform(get("/api/security-principal")
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
					.param("userId", "999"))
				.andExpect(status().isOk())
				.andExpect(content().string("123"))
				.andExpect(result -> assertNull(result.getRequest().getSession(false)));
		mockMvc.perform(post("/api/security-probe").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(result -> assertNull(result.getRequest().getSession(false)));
		mockMvc.perform(get("/api/security-principal"))
				.andExpect(status().isUnauthorized());
		verify(authSessionRepository, times(2)).findByIdAndGuardianId(SESSION_ID, GUARDIAN_ID);
	}

	@Test
	void 발급_후_60초가_지나도_만료되지_않은_Access_Token은_인증에_성공한다() throws Exception {
		stubActiveSession();
		Instant issuedAt = Instant.now().minusSeconds(600);
		String token = encodeToken(validClaims()
				.issuedAt(issuedAt)
				.expiresAt(issuedAt.plusSeconds(1800))
				.build());

		mockMvc.perform(get("/api/security-principal").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(content().string("123"));
	}

	@Test
	void 존재하지_않는_세션의_Access_Token은_인증에_실패한다() throws Exception {
		when(authSessionRepository.findByIdAndGuardianId(SESSION_ID, GUARDIAN_ID)).thenReturn(Optional.empty());
		String token = accessTokenService.issueAccessToken(GUARDIAN_ID, SESSION_ID);

		assertAuthenticationFailure(token);
		verify(authSessionRepository).findByIdAndGuardianId(SESSION_ID, GUARDIAN_ID);
	}

	@Test
	void 세션이_폐기되면_동일한_Access_Token으로_다시_인증할_수_없다() throws Exception {
		AuthSession session = stubActiveSession();
		String token = accessTokenService.issueAccessToken(GUARDIAN_ID, SESSION_ID);
		mockMvc.perform(get("/api/security-probe").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk());

		session.revoke(Instant.now(), "LOGOUT");

		assertAuthenticationFailure(token);
		verify(authSessionRepository, times(2)).findByIdAndGuardianId(SESSION_ID, GUARDIAN_ID);
	}

	@Test
	void 세션_만료_시각에_도달하면_Access_Token이_만료되지_않아도_인증에_실패한다() throws Exception {
		AuthSession expiredSession = new AuthSession(GUARDIAN_ID, Instant.now());
		when(authSessionRepository.findByIdAndGuardianId(SESSION_ID, GUARDIAN_ID))
				.thenReturn(Optional.of(expiredSession));
		String token = accessTokenService.issueAccessToken(GUARDIAN_ID, SESSION_ID);

		assertAuthenticationFailure(token);
	}

	@Test
	void 세션_소유자가_Access_Token의_사용자와_다르면_인증에_실패한다() throws Exception {
		stubActiveSession();
		String ownerToken = accessTokenService.issueAccessToken(GUARDIAN_ID, SESSION_ID);
		mockMvc.perform(get("/api/security-probe").header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isOk());
		String otherToken = accessTokenService.issueAccessToken(999L, SESSION_ID);

		assertAuthenticationFailure(otherToken);
		verify(authSessionRepository).findByIdAndGuardianId(SESSION_ID, 999L);
	}

	@Test
	void 만료된_Access_Token은_세션을_조회하지_않고_인증에_실패한다() throws Exception {
		Instant now = Instant.now();
		String token = encodeToken(validClaims()
				.issuedAt(now.minusSeconds(3600))
				.expiresAt(now.minusSeconds(120))
				.build());

		assertTokenFailure(token, "AUTH_401_000", "토큰이 만료되었습니다.");
		verifyNoInteractions(authSessionRepository);
	}

	@ParameterizedTest
	@MethodSource("sessionLookupExceptions")
	void 세션_조회에_장애가_발생하면_인증_실패_대신_공통_서버_오류를_반환한다(RuntimeException exception) throws Exception {
		when(authSessionRepository.findByIdAndGuardianId(SESSION_ID, GUARDIAN_ID)).thenThrow(exception);
		String token = accessTokenService.issueAccessToken(GUARDIAN_ID, SESSION_ID);

		mockMvc.perform(get("/api/security-probe").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isInternalServerError())
				.andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(jsonPath("$.error.code").value("COMMON_500_000"))
				.andExpect(jsonPath("$.error.message").value("서버 내부 오류입니다."))
				.andExpect(jsonPath("$.error.errorMessage").value(nullValue()));
	}

	@Test
	void 만료되어도_발급자가_다른_Access_Token은_유효하지_않은_토큰_에러를_반환한다() throws Exception {
		Instant now = Instant.now();
		String token = encodeToken(validClaims()
				.issuer("other-issuer")
				.issuedAt(now.minusSeconds(180))
				.expiresAt(now.minusSeconds(120))
				.build());

		assertTokenFailure(token, "AUTH_401_001", "유효하지 않은 토큰입니다.");
		verifyNoInteractions(authSessionRepository);
	}

	@Test
	void 만료되어도_서명이_변조된_Access_Token은_유효하지_않은_토큰_에러를_반환한다() throws Exception {
		Instant now = Instant.now();
		String token = encodeToken(validClaims()
				.issuedAt(now.minusSeconds(180))
				.expiresAt(now.minusSeconds(120))
				.build());
		int signatureIndex = token.lastIndexOf('.') + 1;
		char replacement = token.charAt(signatureIndex) == 'A' ? 'B' : 'A';
		String tampered = token.substring(0, signatureIndex) + replacement + token.substring(signatureIndex + 1);

		assertTokenFailure(tampered, "AUTH_401_001", "유효하지 않은 토큰입니다.");
		verifyNoInteractions(authSessionRepository);
	}

	@Test
	void JWT가_아닌_인증으로_사용자_조회_요청을_하면_공통_인증_실패_응답을_반환한다() throws Exception {
		mockMvc.perform(get("/api/security-principal").with(user("test-user")))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(jsonPath("$.error.code").value("AUTH_401_008"))
				.andExpect(jsonPath("$.error.message").value("로그인이 필요합니다."))
				.andExpect(jsonPath("$.error.errorMessage").value(nullValue()));
	}

	@Test
	void 발급자가_다른_Access_Token으로_요청하면_유효하지_않은_토큰_에러를_반환한다() throws Exception {
		String token = encodeToken(validClaims().issuer("other-issuer").build());

		mockMvc.perform(get("/api/security-principal").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(jsonPath("$.error.code").value("AUTH_401_001"))
				.andExpect(jsonPath("$.error.message").value("유효하지 않은 토큰입니다."))
				.andExpect(jsonPath("$.error.errorMessage").value(nullValue()))
				.andExpect(result -> assertNull(result.getRequest().getSession(false)));
		verifyNoInteractions(authSessionRepository);
	}

	@ParameterizedTest
	@ValueSource(strings = {"test-user", "9223372036854775808"})
	void 사용자_식별자가_Long으로_변환되지_않는_Access_Token은_인증에_실패한다(String subject) throws Exception {
		String token = encodeToken(validClaims().subject(subject).build());

		mockMvc.perform(get("/api/security-probe").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(jsonPath("$.error.code").value("AUTH_401_001"))
				.andExpect(jsonPath("$.error.errorMessage").value(nullValue()));
		verifyNoInteractions(authSessionRepository);
	}

	@Test
	void 세션_식별자가_UUID_형식이_아닌_Access_Token은_인증에_실패한다() throws Exception {
		String token = encodeToken(validClaims().claim("sid", "test-session").build());

		mockMvc.perform(get("/api/security-probe").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(jsonPath("$.error.code").value("AUTH_401_001"))
				.andExpect(jsonPath("$.error.message").value("유효하지 않은 토큰입니다."))
				.andExpect(jsonPath("$.error.errorMessage").value(nullValue()));
		verifyNoInteractions(authSessionRepository);
	}

	@Test
	void Query_Parameter로_Access_Token을_전달하면_인증되지_않는다() throws Exception {
		String token = encodeToken(validClaims().build());

		mockMvc.perform(get("/api/security-principal").param("access_token", token))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void 세션에_인증_정보가_있어도_보호된_경로에_접근할_수_없다() throws Exception {
		MockHttpSession session = new MockHttpSession();
		var authentication = UsernamePasswordAuthenticationToken.authenticated(
				"test-user",
				null,
				AuthorityUtils.NO_AUTHORITIES
		);
		session.setAttribute(
				HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
				new SecurityContextImpl(authentication)
		);

		mockMvc.perform(get("/api/security-probe").session(session))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void 인증된_요청은_보호된_경로에_접근하고_다음_미인증_요청은_차단된다() throws Exception {
		mockMvc.perform(get("/api/security-probe").with(user("test-user")))
				.andExpect(status().isOk());
		mockMvc.perform(post("/api/security-probe").with(user("test-user")))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/security-probe"))
				.andExpect(status().isUnauthorized());
	}

	private JwtClaimsSet.Builder validClaims() {
		Instant now = Instant.now();
		return JwtClaimsSet.builder()
				.issuer("aepisode")
				.audience(List.of("aepisode-api"))
				.subject(GUARDIAN_ID.toString())
				.claim("sid", SESSION_ID.toString())
				.issuedAt(now)
				.expiresAt(now.plusSeconds(60));
	}

	private AuthSession stubActiveSession() {
		AuthSession session = new AuthSession(GUARDIAN_ID, Instant.now().plusSeconds(3600));
		when(authSessionRepository.findByIdAndGuardianId(SESSION_ID, GUARDIAN_ID)).thenReturn(Optional.of(session));
		return session;
	}

	private void assertAuthenticationFailure(String token) throws Exception {
		assertTokenFailure(token, "AUTH_401_001", "유효하지 않은 토큰입니다.");
	}

	private void assertTokenFailure(String token, String code, String message) throws Exception {
		mockMvc.perform(get("/api/security-probe").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(jsonPath("$.error.code").value(code))
				.andExpect(jsonPath("$.error.message").value(message))
				.andExpect(jsonPath("$.error.errorMessage").value(nullValue()));
	}

	private static Stream<RuntimeException> sessionLookupExceptions() {
		return Stream.of(
				new DataAccessResourceFailureException("DB 조회 실패"),
				new CannotCreateTransactionException("트랜잭션 시작 실패")
		);
	}

	private String encodeToken(JwtClaimsSet claims) {
		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).type("at+jwt").build();
		return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
	}

	@TestComponent
	@RestController
	@RequiredArgsConstructor
	static class ProbeController {

		private final AuthenticatedUserService authenticatedUserService;

		@GetMapping({
				"/api/security-probe",
				"/actuator/health",
				"/actuator/env",
				"/swagger-ui.html",
				"/swagger-ui/index.html",
				"/v3/api-docs",
				"/v3/api-docs/swagger-config",
				"/v3/api-docs.yaml"
		})
		String read() {
			return "ok";
		}

		@GetMapping("/api/security-principal")
		Long readPrincipal() {
			return authenticatedUserService.getCurrentUserId();
		}

		@PostMapping({"/api/security-probe", "/actuator/health"})
		String write() {
			return "ok";
		}
	}
}
