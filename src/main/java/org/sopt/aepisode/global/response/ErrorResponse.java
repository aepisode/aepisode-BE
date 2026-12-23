package org.sopt.aepisode.global.response;

import org.sopt.aepisode.global.exception.ErrorCode;

public record ErrorResponse(
		String code,
		String message,
		String errorMessage
) {
	public static ErrorResponse of(ErrorCode errorCode, String errorMessage) {
		return new ErrorResponse(errorCode.getCode(), errorCode.getMessage(), errorMessage);
	}
}
