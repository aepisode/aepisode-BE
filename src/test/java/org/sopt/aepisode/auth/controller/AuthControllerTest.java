package org.sopt.aepisode.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.sopt.aepisode.auth.config.JwtConfig;
import org.sopt.aepisode.auth.config.SecurityConfig;
import org.sopt.aepisode.auth.domain.SocialProvider;
import org.sopt.aepisode.auth.domain.VerifiedSocialLogin;
import org.sopt.aepisode.auth.domain.VerifiedSocialUser;
import org.sopt.aepisode.auth.dto.LogoutRequest;
import org.sopt.aepisode.auth.dto.NonceResponse;
import org.sopt.aepisode.auth.dto.SocialLoginRequest;
import org.sopt.aepisode.auth.dto.SocialLoginResult;
import org.sopt.aepisode.auth.dto.TokenPair;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.auth.exception.RefreshTokenReuseException;
import org.sopt.aepisode.auth.service.AccessTokenService;
import org.sopt.aepisode.auth.service.AuthSessionService;
import org.sopt.aepisode.auth.service.NonceService;
import org.sopt.aepisode.auth.service.TokenReissueService;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.global.exception.CommonErrorCode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@WebMvcTest(controllers = AuthController.class)
@Import({SecurityConfig.class, JwtConfig.class, AccessTokenService.class})
@ActiveProfiles("test")
class AuthControllerTest {

	private static final String NONCE_PATH = "/api/v1/auth/social/nonce";
	private static final String NONCE = "A".repeat(43);
	private static final String LOGIN_PATH = "/api/v1/auth/social/login";
	private static final String IDENTITY_TOKEN = "test-identity-token";
	private static final String LOGIN_BODY = """
			{"provider":"GOOGLE","identityToken":"%s","nonce":"%s"}
			""".formatted(IDENTITY_TOKEN, NONCE);
	private static final String REFRESH_PATH = "/api/v1/auth/token/refresh";
	private static final String LOGOUT_PATH = "/api/v1/auth/logout";
	private static final Long GUARDIAN_ID = 1L;
	private static final UUID SESSION_ID = UUID.randomUUID();
	private static final String REFRESH_TOKEN = "test-refresh-token";
	private static final UUID REQUEST_ID = UUID.randomUUID();
	private static final String REQUEST_BODY = """
			{"refreshToken":"%s","requestId":"%s"}
			""".formatted(REFRESH_TOKEN, REQUEST_ID);
	private static final String LOGOUT_BODY = """
			{"refreshToken":"%s"}
			""".formatted(REFRESH_TOKEN);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private AccessTokenService accessTokenService;

	@Autowired
	private JwtEncoder jwtEncoder;

	@MockitoBean
	private TokenReissueService tokenReissueService;

	@MockitoBean
	private AuthSessionService authSessionService;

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
	@EnumSource(SocialProvider.class)
	void Access_Token_없이_소셜_로그인_제공자별_Nonce를_발급받을_수_있다(SocialProvider provider) throws Exception {
		when(nonceService.issueNonce(provider)).thenReturn(NONCE);

		mockMvc.perform(post(NONCE_PATH)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"provider\":\"%s\"}".formatted(provider.name())))
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.nonce").value(NONCE))
				.andExpect(jsonPath("$.error").value(nullValue()))
				.andExpect(result -> assertNull(result.getRequest().getSession(false)));
		verify(nonceService).issueNonce(provider);
		verifyNoMoreInteractions(nonceService);
		verifyNoInteractions(authSessionService, tokenReissueService);
	}

	@Test
	void 유효하지_않은_Access_Token이_헤더에_있어도_Nonce를_발급받을_수_있다() throws Exception {
		when(nonceService.issueNonce(SocialProvider.APPLE)).thenReturn(NONCE);

		mockMvc.perform(post(NONCE_PATH)
						.header(HttpHeaders.AUTHORIZATION, "Bearer invalid-access-token")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"provider\":\"APPLE\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.nonce").value(NONCE));
		verify(nonceService).issueNonce(SocialProvider.APPLE);
		verifyNoInteractions(authSessionService, tokenReissueService);
	}

	@ParameterizedTest
	@ValueSource(strings = {"{}", "{\"provider\":null}", "{\"provider\":\"\"}", "{\"provider\":\"KAKAO\"}"})
	void 소셜_로그인_제공자가_누락되거나_유효하지_않으면_Nonce_발급을_요청할_수_없다(String body) throws Exception {
		mockMvc.perform(post(NONCE_PATH).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(jsonPath("$.error.code").value("COMMON_400_002"))
				.andExpect(jsonPath("$.error.message").value("입력값이 올바르지 않습니다."))
				.andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));
		verifyNoInteractions(nonceService, authSessionService, tokenReissueService);
	}

	@Test
	void Nonce_저장에_실패하면_내부_정보를_노출하지_않고_500을_반환한다() throws Exception {
		when(nonceService.issueNonce(SocialProvider.GOOGLE))
				.thenThrow(new IllegalStateException("test-internal-error"));

		mockMvc.perform(post(NONCE_PATH)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"provider\":\"GOOGLE\"}"))
				.andExpect(status().isInternalServerError())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(jsonPath("$.error.code").value("COMMON_500_000"))
				.andExpect(jsonPath("$.error.message").value("서버 내부 오류입니다."))
				.andExpect(jsonPath("$.error.errorMessage").value(nullValue()))
				.andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));
		verifyNoInteractions(authSessionService, tokenReissueService);
	}

	@Test
	void Nonce_발급_POST_외에는_AT_인증이_유지된다() throws Exception {
		mockMvc.perform(get(NONCE_PATH)).andExpect(status().isUnauthorized());
		verifyNoInteractions(nonceService, authSessionService, tokenReissueService);
	}

	@Test
	void Nonce_발급_응답을_문자열로_변환하면_Nonce_원문을_노출하지_않는다() {
		assertThat(new NonceResponse(NONCE).toString()).doesNotContain(NONCE);
	}

	@Test
	void Access_Token_없이_소셜_로그인을_요청하면_검증_이후_로그인_결과를_반환한다() throws Exception {
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.GOOGLE, "test-subject");
		VerifiedSocialLogin verifiedLogin = new VerifiedSocialLogin(user, NONCE, null);
		when(authSessionService.verifySocialLogin(SocialProvider.GOOGLE, IDENTITY_TOKEN, null, NONCE))
				.thenReturn(verifiedLogin);
		when(authSessionService.login(verifiedLogin)).thenReturn(new SocialLoginResult("new-access-token", "new-refresh-token", true));

		assertSuccess(mockMvc.perform(post(LOGIN_PATH)
				.contentType(MediaType.APPLICATION_JSON)
				.content(LOGIN_BODY)))
				.andExpect(jsonPath("$.data.isNewUser").value(true))
				.andExpect(result -> assertNull(result.getRequest().getSession(false)));

		InOrder order = inOrder(authSessionService);
		order.verify(authSessionService).verifySocialLogin(SocialProvider.GOOGLE, IDENTITY_TOKEN, null, NONCE);
		order.verify(authSessionService).login(verifiedLogin);
		verifyNoMoreInteractions(authSessionService);
		verifyNoInteractions(tokenReissueService);
	}

	@Test
	void 유효하지_않은_Access_Token이_헤더에_있어도_소셜_로그인을_요청할_수_있다() throws Exception {
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.GOOGLE, "test-subject");
		VerifiedSocialLogin verifiedLogin = new VerifiedSocialLogin(user, NONCE, null);
		when(authSessionService.verifySocialLogin(SocialProvider.GOOGLE, IDENTITY_TOKEN, null, NONCE))
				.thenReturn(verifiedLogin);
		when(authSessionService.login(verifiedLogin)).thenReturn(new SocialLoginResult("new-access-token", "new-refresh-token", false));

		assertSuccess(mockMvc.perform(post(LOGIN_PATH)
				.header(HttpHeaders.AUTHORIZATION, "Bearer invalid-access-token")
				.contentType(MediaType.APPLICATION_JSON)
				.content(LOGIN_BODY)))
				.andExpect(jsonPath("$.data.isNewUser").value(false));
		verify(authSessionService).verifySocialLogin(SocialProvider.GOOGLE, IDENTITY_TOKEN, null, NONCE);
		verify(authSessionService).login(verifiedLogin);
		verifyNoMoreInteractions(authSessionService);
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"{}",
			"{\"identityToken\":\"test-identity-token\",\"nonce\":\"test-nonce\"}",
			"{\"provider\":\"KAKAO\",\"identityToken\":\"test-identity-token\",\"nonce\":\"test-nonce\"}",
			"{\"provider\":\"GOOGLE\",\"identityToken\":\" \",\"nonce\":\"test-nonce\"}",
			"{\"provider\":\"GOOGLE\",\"identityToken\":null,\"nonce\":\"test-nonce\"}",
			"{\"provider\":\"APPLE\",\"identityToken\":\"test-identity-token\",\"nonce\":\"test-nonce\"}",
			"{\"provider\":\"APPLE\",\"identityToken\":\"test-identity-token\",\"authorizationCode\":\" \",\"nonce\":\"test-nonce\"}",
			"{\"provider\":\"GOOGLE\",\"identityToken\":\"test-identity-token\"}",
			"{\"provider\":\"GOOGLE\",\"identityToken\":\"test-identity-token\",\"nonce\":null}",
			"{\"provider\":\"GOOGLE\",\"identityToken\":\"test-identity-token\",\"nonce\":\" \"}",
			"{\"provider\":\"APPLE\",\"identityToken\":\"test-identity-token\",\"authorizationCode\":\"test-code\"}",
			"{\"provider\":\"APPLE\",\"identityToken\":\"test-identity-token\",\"authorizationCode\":\"test-code\",\"nonce\":null}",
			"{\"provider\":\"APPLE\",\"identityToken\":\"test-identity-token\",\"authorizationCode\":\"test-code\",\"nonce\":\" \"}"
	})
	void 소셜_로그인_필수_값이_누락되거나_유효하지_않으면_400을_반환한다(String body) throws Exception {
		mockMvc.perform(post(LOGIN_PATH).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(jsonPath("$.error.code").value("COMMON_400_002"))
				.andExpect(jsonPath("$.error.message").value("입력값이 올바르지 않습니다."))
				.andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));
		verifyNoInteractions(authSessionService, tokenReissueService);
	}

	@Test
	void 비활성화된_소셜_제공자로_요청하면_400을_반환한다() throws Exception {
		when(authSessionService.verifySocialLogin(SocialProvider.APPLE, IDENTITY_TOKEN, "test-code", NONCE))
				.thenThrow(new BusinessException(CommonErrorCode.INVALID_INPUT));

		mockMvc.perform(post(LOGIN_PATH).contentType(MediaType.APPLICATION_JSON).content("""
				{"provider":"APPLE","identityToken":"test-identity-token","authorizationCode":"test-code","nonce":"%s"}
				""".formatted(NONCE)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(jsonPath("$.error.code").value("COMMON_400_002"))
				.andExpect(jsonPath("$.error.message").value("입력값이 올바르지 않습니다."))
				.andExpect(jsonPath("$.error.errorMessage").value(nullValue()));
		verify(authSessionService).verifySocialLogin(SocialProvider.APPLE, IDENTITY_TOKEN, "test-code", NONCE);
		verifyNoMoreInteractions(authSessionService);
	}

	@Test
	void 소셜_토큰_검증에_실패하면_401을_반환하고_로그인하지_않는다() throws Exception {
		when(authSessionService.verifySocialLogin(SocialProvider.GOOGLE, IDENTITY_TOKEN, null, NONCE))
				.thenThrow(new BusinessException(AuthErrorCode.INVALID_CREDENTIALS));

		mockMvc.perform(post(LOGIN_PATH).contentType(MediaType.APPLICATION_JSON).content(LOGIN_BODY))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(jsonPath("$.error.code").value("AUTH_401_004"))
				.andExpect(jsonPath("$.error.message").value("인증 정보가 올바르지 않습니다."))
				.andExpect(jsonPath("$.error.errorMessage").value(nullValue()));
		verify(authSessionService).verifySocialLogin(SocialProvider.GOOGLE, IDENTITY_TOKEN, null, NONCE);
		verifyNoMoreInteractions(authSessionService);
	}

	@Test
	void 소셜_토큰이_유효해도_Nonce를_이미_소비했으면_401을_반환한다() throws Exception {
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.GOOGLE, "test-subject");
		VerifiedSocialLogin verifiedLogin = new VerifiedSocialLogin(user, NONCE, null);
		when(authSessionService.verifySocialLogin(SocialProvider.GOOGLE, IDENTITY_TOKEN, null, NONCE))
				.thenReturn(verifiedLogin);
		when(authSessionService.login(verifiedLogin))
				.thenThrow(new BusinessException(AuthErrorCode.INVALID_CREDENTIALS));

		mockMvc.perform(post(LOGIN_PATH).contentType(MediaType.APPLICATION_JSON).content(LOGIN_BODY))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(jsonPath("$.error.code").value("AUTH_401_004"))
				.andExpect(jsonPath("$.error.message").value("인증 정보가 올바르지 않습니다."))
				.andExpect(jsonPath("$.error.errorMessage").value(nullValue()));
		verify(authSessionService).verifySocialLogin(SocialProvider.GOOGLE, IDENTITY_TOKEN, null, NONCE);
		verify(authSessionService).login(verifiedLogin);
		verifyNoMoreInteractions(authSessionService);
	}

	@Test
	void 소셜_로그인_제공자_서버에_장애가_발생하면_502를_반환한다() throws Exception {
		when(authSessionService.verifySocialLogin(SocialProvider.GOOGLE, IDENTITY_TOKEN, null, NONCE))
				.thenThrow(new BusinessException(AuthErrorCode.SOCIAL_LOGIN_SERVER_ERROR));

		mockMvc.perform(post(LOGIN_PATH).contentType(MediaType.APPLICATION_JSON).content(LOGIN_BODY))
				.andExpect(status().isBadGateway())
				.andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(jsonPath("$.error.code").value("AUTH_502_001"))
				.andExpect(jsonPath("$.error.message").value("소셜 로그인 서버와 연결하지 못했습니다."))
				.andExpect(jsonPath("$.error.errorMessage").value(nullValue()));
		verify(authSessionService).verifySocialLogin(SocialProvider.GOOGLE, IDENTITY_TOKEN, null, NONCE);
		verifyNoMoreInteractions(authSessionService);
	}

	@Test
	void 소셜_로그인_POST_외에는_AT_인증이_유지된다() throws Exception {
		mockMvc.perform(get(LOGIN_PATH)).andExpect(status().isUnauthorized());
		verifyNoInteractions(authSessionService, tokenReissueService);
	}

	@Test
	void 소셜_로그인_요청을_문자열로_변환하면_토큰과_인가_코드와_Nonce_원문을_노출하지_않는다() {
		assertThat(new SocialLoginRequest(SocialProvider.APPLE, IDENTITY_TOKEN, "test-authorization-code", NONCE).toString())
				.doesNotContain(IDENTITY_TOKEN, "test-authorization-code", NONCE);
	}

	@Test
	void Access_Token_없이_재발급을_요청하면_새_AT와_RT를_반환한다() throws Exception {
		stubTokenPair();

		assertSuccess(mockMvc.perform(post(REFRESH_PATH)
				.contentType(MediaType.APPLICATION_JSON)
				.content(REQUEST_BODY)))
				.andExpect(result -> assertNull(result.getRequest().getSession(false)));
		verify(tokenReissueService).reissue(REFRESH_TOKEN, REQUEST_ID);
		verifyNoInteractions(authSessionService);
	}

	@Test
	void 유효하지_않은_Access_Token이_헤더에_있어도_RT로_재발급을_요청할_수_있다() throws Exception {
		stubTokenPair();

		assertSuccess(mockMvc.perform(post(REFRESH_PATH)
				.header(HttpHeaders.AUTHORIZATION, "Bearer invalid-access-token")
				.contentType(MediaType.APPLICATION_JSON)
				.content(REQUEST_BODY)));
		verify(tokenReissueService).reissue(REFRESH_TOKEN, REQUEST_ID);
		verifyNoInteractions(authSessionService);
	}

	@ParameterizedTest
	@ValueSource(strings = {"{}", "{\"refreshToken\":\"test-refresh-token\"}",
			"{\"refreshToken\":\"test-refresh-token\",\"requestId\":null}",
			"{\"refreshToken\":\"test-refresh-token\",\"requestId\":\"invalid-uuid\"}",
			"{\"refreshToken\":null,\"requestId\":\"f9f39f41-d92a-4ec2-9d35-fff86d2c7e0a\"}",
			"{\"refreshToken\":\"  \",\"requestId\":\"f9f39f41-d92a-4ec2-9d35-fff86d2c7e0a\"}"})
	void 필수_값이_누락되거나_형식이_잘못되면_재발급을_요청할_수_없다(String body) throws Exception {
		mockMvc.perform(post(REFRESH_PATH).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(jsonPath("$.error.code").value("COMMON_400_002"))
				.andExpect(jsonPath("$.error.message").value("입력값이 올바르지 않습니다."))
				.andExpect(jsonPath("$.error.errorMessage").isNotEmpty())
				.andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));
		verifyNoInteractions(tokenReissueService, authSessionService);
	}

	@Test
	void 요청_본문이_JSON이_아니면_지원하지_않는_미디어_타입으로_실패한다() throws Exception {
		mockMvc.perform(post(REFRESH_PATH).contentType(MediaType.TEXT_PLAIN).content(REQUEST_BODY))
				.andExpect(status().isUnsupportedMediaType())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(jsonPath("$.error.code").value("COMMON_415_000"))
				.andExpect(jsonPath("$.error.message").value("지원하지 않는 미디어 타입입니다."))
				.andExpect(jsonPath("$.error.errorMessage").value(nullValue()));
		verifyNoInteractions(tokenReissueService, authSessionService);
	}

	@Test
	void 유효하지_않은_Refresh_Token을_제출하면_401을_반환한다() throws Exception {
		when(tokenReissueService.reissue(REFRESH_TOKEN, REQUEST_ID))
				.thenThrow(new BusinessException(AuthErrorCode.INVALID_REFRESH_TOKEN));

		assertInvalidRefreshToken();
	}

	@Test
	void Refresh_Token_재사용이_탐지되면_동일한_401_응답을_반환한다() throws Exception {
		when(tokenReissueService.reissue(REFRESH_TOKEN, REQUEST_ID))
				.thenThrow(new RefreshTokenReuseException());

		assertInvalidRefreshToken();
	}

	@Test
	void 예상하지_못한_오류가_발생하면_내부_상세_정보를_노출하지_않고_500을_반환한다() throws Exception {
		when(tokenReissueService.reissue(REFRESH_TOKEN, REQUEST_ID))
				.thenThrow(new IllegalStateException("test-internal-error"));

		mockMvc.perform(post(REFRESH_PATH).contentType(MediaType.APPLICATION_JSON).content(REQUEST_BODY))
				.andExpect(status().isInternalServerError())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(jsonPath("$.error.code").value("COMMON_500_000"))
				.andExpect(jsonPath("$.error.message").value("서버 내부 오류입니다."))
				.andExpect(jsonPath("$.error.errorMessage").value(nullValue()))
				.andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));
	}

	@Test
	void 재발급과_로그아웃_POST_외에는_AT_인증이_유지된다() throws Exception {
		mockMvc.perform(get(REFRESH_PATH)).andExpect(status().isUnauthorized());
		mockMvc.perform(get(LOGOUT_PATH)
				.header(HttpHeaders.AUTHORIZATION, "Bearer invalid-access-token"))
				.andExpect(status().isUnauthorized());
		verifyNoInteractions(tokenReissueService, authSessionService);
	}

	@Test
	void AT_없이_RT로_로그아웃하면_세션을_폐기하고_200을_반환한다() throws Exception {
		assertLogoutSuccess(mockMvc.perform(post(LOGOUT_PATH)
				.contentType(MediaType.APPLICATION_JSON)
				.content(LOGOUT_BODY)));

		verify(authSessionService).logout(REFRESH_TOKEN);
		verifyNoMoreInteractions(authSessionService);
		verifyNoInteractions(tokenReissueService);
	}

	@Test
	void 유효하지_않은_AT가_헤더에_있어도_RT로_로그아웃할_수_있다() throws Exception {
		assertLogoutSuccess(mockMvc.perform(post(LOGOUT_PATH)
				.header(HttpHeaders.AUTHORIZATION, "Bearer invalid-access-token")
				.contentType(MediaType.APPLICATION_JSON)
				.content(LOGOUT_BODY)));

		verify(authSessionService).logout(REFRESH_TOKEN);
		verifyNoMoreInteractions(authSessionService);
		verifyNoInteractions(tokenReissueService);
	}

	@Test
	void 만료된_AT가_헤더에_있어도_RT로_로그아웃할_수_있다() throws Exception {
		Instant now = Instant.now();
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer("aepisode")
				.audience(List.of("aepisode-api"))
				.subject(GUARDIAN_ID.toString())
				.claim("sid", SESSION_ID.toString())
				.issuedAt(now.minusSeconds(3600))
				.expiresAt(now.minusSeconds(1800))
				.build();
		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).type("at+jwt").build();
		String accessToken = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();

		assertLogoutSuccess(mockMvc.perform(post(LOGOUT_PATH)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content(LOGOUT_BODY)));

		verify(authSessionService).logout(REFRESH_TOKEN);
		verifyNoMoreInteractions(authSessionService);
		verifyNoInteractions(tokenReissueService);
	}

	@Test
	void 로그아웃_요청의_미디어_타입을_지원하지_않으면_415를_반환한다() throws Exception {
		mockMvc.perform(post(LOGOUT_PATH)
						.contentType(MediaType.TEXT_PLAIN)
						.content(LOGOUT_BODY))
				.andExpect(status().isUnsupportedMediaType())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(jsonPath("$.error.code").value("COMMON_415_000"))
				.andExpect(jsonPath("$.error.message").value("지원하지 않는 미디어 타입입니다."))
				.andExpect(jsonPath("$.error.errorMessage").value(nullValue()));
		verifyNoInteractions(authSessionService, tokenReissueService);
	}

	@ParameterizedTest
	@ValueSource(strings = {"{}", "{\"refreshToken\":null}", "{\"refreshToken\":\" \"}"})
	void RT_없이_로그아웃을_요청하면_400을_반환한다(String body) throws Exception {
		mockMvc.perform(post(LOGOUT_PATH)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(jsonPath("$.error.code").value("COMMON_400_002"))
				.andExpect(jsonPath("$.error.message").value("입력값이 올바르지 않습니다."))
				.andExpect(jsonPath("$.error.errorMessage").isNotEmpty())
				.andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));
		verifyNoInteractions(authSessionService, tokenReissueService);
	}

	@Test
	void 유효하지_않은_RT로_로그아웃하면_401을_반환한다() throws Exception {
		doThrow(new BusinessException(AuthErrorCode.INVALID_REFRESH_TOKEN))
				.when(authSessionService).logout(REFRESH_TOKEN);

		mockMvc.perform(post(LOGOUT_PATH)
						.contentType(MediaType.APPLICATION_JSON)
						.content(LOGOUT_BODY))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(jsonPath("$.error.code").value("AUTH_401_005"))
				.andExpect(jsonPath("$.error.message").value("재발급 토큰이 유효하지 않습니다."))
				.andExpect(jsonPath("$.error.errorMessage").value(nullValue()));
		verify(authSessionService).logout(REFRESH_TOKEN);
		verifyNoMoreInteractions(authSessionService);
		verifyNoInteractions(tokenReissueService);
	}

	@Test
	void 같은_RT로_로그아웃을_반복해도_200을_반환한다() throws Exception {
		String accessToken = accessTokenService.issueAccessToken(GUARDIAN_ID, SESSION_ID);

		for (int attempt = 0; attempt < 2; attempt++) {
			assertLogoutSuccess(mockMvc.perform(post(LOGOUT_PATH)
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
					.contentType(MediaType.APPLICATION_JSON)
					.content(LOGOUT_BODY)));
		}

		verify(authSessionService, times(2)).logout(REFRESH_TOKEN);
		verifyNoMoreInteractions(authSessionService);
		verifyNoInteractions(tokenReissueService);
	}

	@Test
	void 로그아웃_요청을_문자열로_변환하면_RT_원문을_노출하지_않는다() {
		assertThat(new LogoutRequest(REFRESH_TOKEN).toString()).doesNotContain(REFRESH_TOKEN);
	}

	private void assertLogoutSuccess(ResultActions result) throws Exception {
		result.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(jsonPath("$.error").value(nullValue()))
				.andExpect(resultAction -> assertNull(resultAction.getRequest().getSession(false)));
	}

	private void stubTokenPair() {
		when(tokenReissueService.reissue(REFRESH_TOKEN, REQUEST_ID))
				.thenReturn(new TokenPair("new-access-token", "new-refresh-token"));
	}

	private ResultActions assertSuccess(ResultActions result) throws Exception {
		return result.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.accessToken").value("new-access-token"))
				.andExpect(jsonPath("$.data.refreshToken").value("new-refresh-token"))
				.andExpect(jsonPath("$.error").value(nullValue()));
	}

	private void assertInvalidRefreshToken() throws Exception {
		mockMvc.perform(post(REFRESH_PATH).contentType(MediaType.APPLICATION_JSON).content(REQUEST_BODY))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(jsonPath("$.error.code").value("AUTH_401_005"))
				.andExpect(jsonPath("$.error.message").value("재발급 토큰이 유효하지 않습니다."))
				.andExpect(jsonPath("$.error.errorMessage").value(nullValue()));
		verify(tokenReissueService).reissue(REFRESH_TOKEN, REQUEST_ID);
		verifyNoInteractions(authSessionService);
	}
}
