package org.sopt.aepisode.auth.dto;

import jakarta.validation.constraints.NotNull;
import org.sopt.aepisode.auth.domain.SocialProvider;

public record NonceRequest(
		@NotNull(message = "소셜 로그인 제공자를 입력해 주세요.")
		SocialProvider provider
) {
}
