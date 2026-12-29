package org.sopt.aepisode.auth.controller;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.sopt.aepisode.auth.config.JwtConfig;
import org.sopt.aepisode.auth.config.SecurityConfig;
import org.sopt.aepisode.auth.dto.TokenPair;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.auth.exception.RefreshTokenReuseException;
import org.sopt.aepisode.auth.service.AuthSessionService;
import org.sopt.aepisode.auth.service.TokenReissueService;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@WebMvcTest(controllers = AuthController.class)
@Import({SecurityConfig.class, JwtConfig.class})
@ActiveProfiles("test")
class AuthControllerTest {

	private static final String REFRESH_PATH = "/api/v1/auth/token/refresh";
	private static final String REFRESH_TOKEN = "test-refresh-token";
	private static final UUID REQUEST_ID = UUID.randomUUID();
	private static final String REQUEST_BODY = """
			{"refreshToken":"%s","requestId":"%s"}
			""".formatted(REFRESH_TOKEN, REQUEST_ID);

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private TokenReissueService tokenReissueService;

	@MockitoBean
	private AuthSessionService authSessionService;

	@DynamicPropertySource
	static void registerJwtSecret(DynamicPropertyRegistry registry) {
		byte[] key = new byte[32];
		new SecureRandom().nextBytes(key);
		String secret = Base64.getEncoder().encodeToString(key);
		registry.add("jwt.secret", () -> secret);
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
	void 재발급_POST_외에는_AT_인증이_유지된다() throws Exception {
		mockMvc.perform(get(REFRESH_PATH)).andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/v1/auth/logout")
				.header(HttpHeaders.AUTHORIZATION, "Bearer invalid-access-token"))
				.andExpect(status().isUnauthorized());
		verifyNoInteractions(tokenReissueService, authSessionService);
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
