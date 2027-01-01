package org.sopt.aepisode.child.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.global.exception.ErrorCode;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ChildErrorCode implements ErrorCode {
	CHILD_NOT_FOUND(HttpStatus.NOT_FOUND, "CHILD_404_001", "등록된 아이 정보가 없습니다.");

	private final HttpStatus httpStatus;
	private final String code;
	private final String message;
}
