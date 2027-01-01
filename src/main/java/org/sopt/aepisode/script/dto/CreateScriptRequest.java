package org.sopt.aepisode.script.dto;

import jakarta.validation.constraints.NotNull;

public record CreateScriptRequest(
		@NotNull(message = "고민을 입력해 주세요.")
		String worry
) {
}
