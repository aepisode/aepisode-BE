package org.sopt.aepisode.script.infrastructure;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record ScriptGenerationMessage(
		@NotNull(message = "대본 ID는 필수입니다.")
		@Positive(message = "대본 ID는 양수여야 합니다.")
		Long scriptId
) {
}
