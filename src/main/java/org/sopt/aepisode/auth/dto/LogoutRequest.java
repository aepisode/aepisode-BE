package org.sopt.aepisode.auth.dto;

import jakarta.validation.constraints.NotBlank;

public record LogoutRequest(
		@NotBlank(message = "리프레시 토큰을 입력해 주세요.")
		String refreshToken
) {
	@Override
	public String toString() {
		return "LogoutRequest[redacted]";
	}
}
