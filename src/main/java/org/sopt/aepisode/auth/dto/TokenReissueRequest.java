package org.sopt.aepisode.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record TokenReissueRequest(
		@NotBlank(message = "리프레시 토큰을 입력해 주세요.")
		String refreshToken,
		@NotNull(message = "재발급 요청 식별자를 입력해 주세요.")
		UUID requestId
) {
	@Override
	public String toString() {
		return "TokenReissueRequest[redacted]";
	}
}
