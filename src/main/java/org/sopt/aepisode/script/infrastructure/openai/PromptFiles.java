package org.sopt.aepisode.script.infrastructure.openai;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.springframework.core.io.ClassPathResource;

final class PromptFiles {

	private PromptFiles() {
	}

	static String read(String fileName) {
		try {
			return new ClassPathResource("prompts/script/" + fileName).getContentAsString(StandardCharsets.UTF_8);
		} catch (IOException exception) {
			throw new UncheckedIOException(exception);
		}
	}
}
