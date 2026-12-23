package org.sopt.aepisode.global.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum CommonErrorCode implements ErrorCode {
	TEST_ERROR(HttpStatus.CONTINUE, "100_000", "테스트 에러입니다."),

	BAD_REQUEST(HttpStatus.BAD_REQUEST, "400_000", "잘못된 요청입니다."),
	INVALID_FILE_FORMAT(HttpStatus.BAD_REQUEST, "400_001", "업로드된 파일 형식이 올바르지 않습니다."),
	INVALID_INPUT(HttpStatus.BAD_REQUEST, "400_002", "입력값이 올바르지 않습니다."),
	NULL_VALUE(HttpStatus.BAD_REQUEST, "400_003", "Null 값이 들어왔습니다."),

	TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "401_000", "토큰이 만료되었습니다."),
	TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "401_001", "유효하지 않은 토큰입니다."),
	TOKEN_NOT_FOUND(HttpStatus.UNAUTHORIZED, "401_002", "토큰이 존재하지 않습니다."),
	TOKEN_UNSUPPORTED(HttpStatus.UNAUTHORIZED, "401_003", "지원하지 않는 토큰 형식입니다."),
	INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "401_004", "인증 정보가 올바르지 않습니다."),
	INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "401_005", "재발급 토큰이 유효하지 않습니다."),
	INVALID_ACCESS_TOKEN(HttpStatus.UNAUTHORIZED, "401_006", "접근 토큰이 유효하지 않습니다."),
	TOKEN_NOT_CREATED(HttpStatus.UNAUTHORIZED, "401_007", "토큰이 생성되지 않았습니다."),
	INVALID_LOGIN(HttpStatus.UNAUTHORIZED, "401_008", "로그인이 필요합니다."),
	REFRESH_TOKEN_MISMATCH(HttpStatus.UNAUTHORIZED, "401_009", "저장된 리프레시 토큰과 일치하지 않습니다."),
	EXPIRED_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "401_010", "리프레시 토큰이 만료되었습니다."),
	REFRESH_TOKEN_NOT_FOUND(HttpStatus.UNAUTHORIZED, "401_011", "저장된 리프레시 토큰이 존재하지 않습니다."),

	FORBIDDEN(HttpStatus.FORBIDDEN, "403_000", "접속 권한이 없습니다."),
	ACCESS_DENY(HttpStatus.FORBIDDEN, "403_001", "접근이 거부되었습니다."),
	UNAUTHORIZED_POST_ACCESS(HttpStatus.FORBIDDEN, "403_002", "해당 게시글에 접근할 권한이 없습니다."),

	NOT_FOUND_END_POINT(HttpStatus.NOT_FOUND, "404_000", "요청한 대상이 존재하지 않습니다."),
	USER_NOT_FOUND(HttpStatus.NOT_FOUND, "404_001", "사용자를 찾을 수 없습니다."),
	USER_NOT_FOUND_IN_COOKIE(HttpStatus.NOT_FOUND, "404_002", "쿠키에서 사용자 정보를 찾을 수 없습니다."),
	POST_NOT_FOUND(HttpStatus.NOT_FOUND, "404_003", "요청한 게시글을 찾을 수 없습니다."),
	POST_TYPE_NOT_FOUND(HttpStatus.NOT_FOUND, "404_004", "게시글 타입을 찾을 수 없습니다."),
	COMMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "404_005", "요청한 댓글을 찾을 수 없습니다."),

	METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "405_000", "지원하지 않는 HTTP 메서드입니다."),

	DUPLICATE_EMAIL(HttpStatus.CONFLICT, "409_001", "이미 사용 중인 이메일입니다."),

	UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "415_000", "지원하지 않는 미디어 타입입니다."),

	INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "500_000", "서버 내부 오류입니다.");

	private final HttpStatus httpStatus;
	private final String code;
	private final String message;
}
