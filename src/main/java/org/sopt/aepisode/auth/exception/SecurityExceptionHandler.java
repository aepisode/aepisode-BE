package org.sopt.aepisode.auth.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.global.exception.CommonErrorCode;
import org.sopt.aepisode.global.exception.ErrorCode;
import org.sopt.aepisode.global.response.BaseResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import tools.jackson.databind.json.JsonMapper;

@RequiredArgsConstructor
public class SecurityExceptionHandler implements AuthenticationEntryPoint, AccessDeniedHandler {

	private final JsonMapper jsonMapper;

	@Override
	public void commence(
			HttpServletRequest request,
			HttpServletResponse response,
			AuthenticationException exception
	) throws IOException {
		if (exception instanceof OAuth2AuthenticationException oauth2Exception
				&& OAuth2ErrorCodes.SERVER_ERROR.equals(oauth2Exception.getError().getErrorCode())) {
			writeFailure(response, CommonErrorCode.INTERNAL_SERVER_ERROR);
			return;
		}
		response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
		writeFailure(response, resolveAuthenticationError(exception));
	}

	@Override
	public void handle(
			HttpServletRequest request,
			HttpServletResponse response,
			AccessDeniedException exception
	) throws IOException {
		writeFailure(response, CommonErrorCode.FORBIDDEN);
	}

	private AuthErrorCode resolveAuthenticationError(AuthenticationException exception) {
		if (exception instanceof InsufficientAuthenticationException) {
			return AuthErrorCode.TOKEN_REQUIRED;
		}
		if (exception instanceof InvalidBearerTokenException
				&& exception.getCause() instanceof JwtValidationException validationException
				&& validationException.getErrors().size() == 1
				&& validationException.getErrors().stream().anyMatch(error ->
						AuthErrorCode.TOKEN_EXPIRED.getCode().equals(error.getErrorCode()))) {
			return AuthErrorCode.TOKEN_EXPIRED;
		}
		if (exception instanceof OAuth2AuthenticationException oauth2Exception
				&& (OAuth2ErrorCodes.INVALID_TOKEN.equals(oauth2Exception.getError().getErrorCode())
				|| OAuth2ErrorCodes.INVALID_REQUEST.equals(oauth2Exception.getError().getErrorCode()))) {
			return AuthErrorCode.TOKEN_INVALID;
		}
		return AuthErrorCode.INVALID_LOGIN;
	}

	private void writeFailure(HttpServletResponse response, ErrorCode errorCode) throws IOException {
		response.setStatus(errorCode.getHttpStatus().value());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		jsonMapper.writeValue(response.getOutputStream(), BaseResponse.failure(errorCode));
	}
}
