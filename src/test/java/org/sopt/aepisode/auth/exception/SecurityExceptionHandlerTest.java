package org.sopt.aepisode.auth.exception;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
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
import tools.jackson.databind.json.JsonMapper;

class SecurityExceptionHandlerTest {

	private final JsonMapper jsonMapper = JsonMapper.builder().build();
	private final SecurityExceptionHandler handler = new SecurityExceptionHandler(jsonMapper);

	@ParameterizedTest
	@MethodSource("authenticationExceptions")
	void 인증_실패_원인이_달라도_동일한_실패_응답을_반환한다(AuthenticationException exception) throws Exception {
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
				    "code": "AUTH_401_008",
				    "message": "로그인이 필요합니다.",
				    "errorMessage": null
				  }
				}
				"""));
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

	private static Stream<AuthenticationException> authenticationExceptions() {
		return Stream.of(
				new InsufficientAuthenticationException("missing credentials"),
				new BadCredentialsException("invalid credentials"),
				new CredentialsExpiredException("expired credentials")
		);
	}
}
