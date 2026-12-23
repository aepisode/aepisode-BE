package org.sopt.aepisode.global.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.sopt.aepisode.global.exception.ErrorCode;

public record BaseResponse<T>(
		@JsonProperty("success") boolean isSuccess,
		T data,
		ErrorResponse error
) {
	public static <T> BaseResponse<T> success(T data) {
		return new BaseResponse<>(true, data, null);
	}

	public static BaseResponse<Void> success() {
		return new BaseResponse<>(true, null, null);
	}

	public static BaseResponse<Void> failure(ErrorCode errorCode) {
		return new BaseResponse<>(false, null, ErrorResponse.of(errorCode, null));
	}

	public static BaseResponse<Void> failure(ErrorCode errorCode, String errorMessage) {
		return new BaseResponse<>(false, null, ErrorResponse.of(errorCode, errorMessage));
	}
}
