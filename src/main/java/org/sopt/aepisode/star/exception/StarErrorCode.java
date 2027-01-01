package org.sopt.aepisode.star.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.global.exception.ErrorCode;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum StarErrorCode implements ErrorCode {
	NO_STAR(HttpStatus.CONFLICT, "STAR_409_001", "사용할 수 있는 별이 없습니다.");

	private final HttpStatus httpStatus;
	private final String code;
	private final String message;
}
