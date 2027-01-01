package org.sopt.aepisode.script.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.global.exception.ErrorCode;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ScriptErrorCode implements ErrorCode {
	INVALID_WORRY_LENGTH(HttpStatus.BAD_REQUEST, "SCRIPT_400_001", "고민은 5자 이상 300자 이하로 입력해 주세요."),
	PHONE_NUMBER_INCLUDED(HttpStatus.BAD_REQUEST, "SCRIPT_400_002", "전화번호를 지우고 다시 입력해 주세요."),
	SCRIPT_NOT_FOUND(HttpStatus.NOT_FOUND, "SCRIPT_404_001", "대본을 찾을 수 없습니다."),
	ALREADY_GENERATING(HttpStatus.CONFLICT, "SCRIPT_409_001", "이미 대본을 만들고 있습니다."),
	UNSAFE_WORRY(HttpStatus.UNPROCESSABLE_CONTENT, "SCRIPT_422_001", "고민을 바꿔 주세요."),
	TOO_MANY_WORRY_CHECKS(HttpStatus.TOO_MANY_REQUESTS, "SCRIPT_429_001", "잠시 후 다시 시도해 주세요."),
	DAILY_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "SCRIPT_429_002", "오늘 만들 수 있는 대본 횟수를 모두 사용했습니다."),
	WORRY_CHECK_FAILED(HttpStatus.SERVICE_UNAVAILABLE, "SCRIPT_503_001", "지금은 대본을 만들 수 없습니다. 잠시 후 다시 시도해 주세요.");

	private final HttpStatus httpStatus;
	private final String code;
	private final String message;
}
