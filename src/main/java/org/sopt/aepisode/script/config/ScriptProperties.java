package org.sopt.aepisode.script.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "script")
public record ScriptProperties(
		@Min(1) int dailyLimit,
		@Min(1) int worryChecksPerMinute,
		@NotNull Duration generationTimeout,
		@NotNull Duration waitingTimeout,
		@NotNull AiModel writer,
		@NotNull AiModel safety
) {

	public record AiModel(@NotBlank String model, @NotBlank String reasoningEffort, @NotNull Duration timeout) {
	}
}
