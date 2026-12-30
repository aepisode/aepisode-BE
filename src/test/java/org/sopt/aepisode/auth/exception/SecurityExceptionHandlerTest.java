package org.sopt.aepisode.auth.exception;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import tools.jackson.databind.json.JsonMapper;

class SecurityExceptionHandlerTest {

	private final JsonMapper jsonMapper = JsonMapper.builder().build();
	private final SecurityExceptionHandler handler = new SecurityExceptionHandler(jsonMapper);

	@ParameterizedTest
	@MethodSource("authenticationExceptions")
	void 인증_실패_원인에_따른_실패_응답을_반환한다(
			AuthenticationException exception,
			AuthErrorCode expectedError
	) throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest();
		MockHttpServletResponse response = new MockHttpServletResponse();

		handler.commence(request, response, exception);

		assertThat(response.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
		assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE)).isEqualTo("Bearer");
		assertThat(MediaType.parseMediaType(response.getContentType()).isCompatibleWith(MediaType.APPLICATION_JSON))
				.isTrue();
		assertThat(response.getCharacterEncoding()).isEqualTo(StandardCharsets.UTF_8.name());
		assertThat(response.getHeader(HttpHeaders.LOCATION)).isNull();
		assertThat(request.getSession(false)).isNull();
		assertThat(jsonMapper.readTree(response.getContentAsString())).isEqualTo(jsonMapper.readTree("""
				{
				  "success": false,
				  "data": null,
				  "error": {
				    "code": "%s",
				    "message": "%s",
				    "errorMessage": null
				  }
				}
				""".formatted(expectedError.getCode(), expectedError.getMessage())));
	}

	@Test
	void 접근_권한이_없으면_공통_실패_응답을_반환한다() throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest();
		MockHttpServletResponse response = new MockHttpServletResponse();

		handler.handle(request, response, new AccessDeniedException("internal security details"));

		assertThat(response.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
		assertThat(MediaType.parseMediaType(response.getContentType()).isCompatibleWith(MediaType.APPLICATION_JSON))
				.isTrue();
		assertThat(response.getCharacterEncoding()).isEqualTo(StandardCharsets.UTF_8.name());
		assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE)).isNull();
		assertThat(response.getHeader(HttpHeaders.LOCATION)).isNull();
		assertThat(request.getSession(false)).isNull();
		assertThat(jsonMapper.readTree(response.getContentAsString())).isEqualTo(jsonMapper.readTree("""
				{
				  "success": false,
				  "data": null,
				  "error": {
				    "code": "COMMON_403_000",
				    "message": "접근 권한이 없습니다.",
				    "errorMessage": null
				  }
				}
				"""));
	}

	private static Stream<Arguments> authenticationExceptions() {
		OAuth2Error expired = new OAuth2Error(AuthErrorCode.TOKEN_EXPIRED.getCode());
		OAuth2Error invalid = new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN);
		return Stream.of(
				Arguments.of(new InsufficientAuthenticationException("missing credentials"), AuthErrorCode.TOKEN_REQUIRED),
				Arguments.of(new InvalidBearerTokenException("invalid token"), AuthErrorCode.TOKEN_INVALID),
				Arguments.of(new OAuth2AuthenticationException(invalid), AuthErrorCode.TOKEN_INVALID),
				Arguments.of(new OAuth2AuthenticationException(new OAuth2Error(OAuth2ErrorCodes.INVALID_REQUEST)),
						AuthErrorCode.TOKEN_INVALID),
				Arguments.of(new InvalidBearerTokenException("expired token",
						new JwtValidationException("expired token", List.of(expired))), AuthErrorCode.TOKEN_EXPIRED),
				Arguments.of(new InvalidBearerTokenException("invalid and expired token",
						new JwtValidationException("invalid and expired token", List.of(expired, invalid))),
						AuthErrorCode.TOKEN_INVALID),
				Arguments.of(new BadCredentialsException("invalid credentials"), AuthErrorCode.INVALID_LOGIN),
				Arguments.of(new CredentialsExpiredException("expired credentials"), AuthErrorCode.INVALID_LOGIN)
		);
	}
}
