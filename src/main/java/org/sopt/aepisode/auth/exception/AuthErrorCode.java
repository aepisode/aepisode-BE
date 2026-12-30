package org.sopt.aepisode.auth.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.global.exception.ErrorCode;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum AuthErrorCode implements ErrorCode {
	TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "AUTH_401_000", "토큰이 만료되었습니다."),
	TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "AUTH_401_001", "유효하지 않은 토큰입니다."),
	TOKEN_NOT_FOUND(HttpStatus.UNAUTHORIZED, "AUTH_401_002", "토큰이 존재하지 않습니다."),
	TOKEN_UNSUPPORTED(HttpStatus.UNAUTHORIZED, "AUTH_401_003", "지원하지 않는 토큰 형식입니다."),
	INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "AUTH_401_004", "인증 정보가 올바르지 않습니다."),
	INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "AUTH_401_005", "재발급 토큰이 유효하지 않습니다."),
	INVALID_ACCESS_TOKEN(HttpStatus.UNAUTHORIZED, "AUTH_401_006", "접근 토큰이 유효하지 않습니다."),
	INVALID_TOKEN(HttpStatus.UNAUTHORIZED, "AUTH_401_007", "토큰이 생성되지 않았습니다."),
	INVALID_LOGIN(HttpStatus.UNAUTHORIZED, "AUTH_401_008", "로그인이 필요합니다."),
	REFRESH_TOKEN_MISMATCH(HttpStatus.UNAUTHORIZED, "AUTH_401_009", "저장된 리프레시 토큰과 일치하지 않습니다."),
	EXPIRED_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "AUTH_401_010", "리프레시 토큰이 만료되었습니다."),
	REFRESH_TOKEN_NOT_FOUND(HttpStatus.UNAUTHORIZED, "AUTH_401_011", "저장된 리프레시 토큰이 존재하지 않습니다."),
	SOCIAL_LOGIN_SERVER_ERROR(HttpStatus.BAD_GATEWAY, "AUTH_502_001", "소셜 로그인 서버와 연결하지 못했습니다.");

	private final HttpStatus httpStatus;
	private final String code;
	private final String message;
}
