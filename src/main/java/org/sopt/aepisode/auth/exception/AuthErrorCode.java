package org.sopt.aepisode.auth.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.global.exception.ErrorCode;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum AuthErrorCode implements ErrorCode {
	AUTHENTICATION_REQUIRED(HttpStatus.UNAUTHORIZED, "AUTH_401_000", "인증이 필요합니다."),
	INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "AUTH_401_001", "재발급 토큰이 유효하지 않습니다.");

	private final HttpStatus httpStatus;
	private final String code;
	private final String message;
}
