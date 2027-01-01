package org.sopt.aepisode.script.infrastructure;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

public record ScriptGenerationMessage(
		@NotNull(message = "작업 종류는 필수입니다.")
		@Pattern(regexp = ScriptGenerationMessage.JOB_TYPE, message = "대본 생성 작업만 처리할 수 있습니다.")
		String jobType,
		@NotNull(message = "대본 ID는 필수입니다.")
		@Positive(message = "대본 ID는 양수여야 합니다.")
		Long scriptId
) {
	private static final String JOB_TYPE = "SCRIPT_GENERATION";

	public static ScriptGenerationMessage of(Long scriptId) {
		return new ScriptGenerationMessage(JOB_TYPE, scriptId);
	}
}
