package org.sopt.aepisode.global.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum CommonErrorCode implements ErrorCode {
	TEST_ERROR(HttpStatus.CONTINUE, "COMMON_100_000", "테스트 에러입니다."),

	BAD_REQUEST(HttpStatus.BAD_REQUEST, "COMMON_400_000", "잘못된 요청입니다."),
	INVALID_FILE_FORMAT(HttpStatus.BAD_REQUEST, "COMMON_400_001", "업로드된 파일 형식이 올바르지 않습니다."),
	INVALID_INPUT(HttpStatus.BAD_REQUEST, "COMMON_400_002", "입력값이 올바르지 않습니다."),
	NULL_VALUE(HttpStatus.BAD_REQUEST, "COMMON_400_003", "Null 값이 들어왔습니다."),

	FORBIDDEN(HttpStatus.FORBIDDEN, "COMMON_403_000", "접근 권한이 없습니다."),

	NOT_FOUND_END_POINT(HttpStatus.NOT_FOUND, "COMMON_404_000", "요청한 대상이 존재하지 않습니다."),

	METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "COMMON_405_000", "지원하지 않는 HTTP 메서드입니다."),

	UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "COMMON_415_000", "지원하지 않는 미디어 타입입니다."),

	INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "COMMON_500_000", "서버 내부 오류입니다.");

	private final HttpStatus httpStatus;
	private final String code;
	private final String message;
}
