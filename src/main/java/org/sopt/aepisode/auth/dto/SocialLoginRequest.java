package org.sopt.aepisode.auth.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.sopt.aepisode.auth.domain.SocialProvider;

public record SocialLoginRequest(
		@NotNull(message = "소셜 로그인 제공자를 입력해 주세요.")
		SocialProvider provider,
		@NotBlank(message = "소셜 로그인 토큰을 입력해 주세요.")
		String identityToken,
		String authorizationCode,
		@NotBlank(message = "Nonce를 입력해 주세요.")
		String nonce
) {
	@JsonIgnore
	@AssertTrue(message = "Apple 로그인 인가 코드를 입력해 주세요.")
	public boolean isAuthorizationCodeValid() {
		return provider != SocialProvider.APPLE
				|| (authorizationCode != null && !authorizationCode.isBlank());
	}

	@Override
	public String toString() {
		return "SocialLoginRequest[redacted]";
	}
}
