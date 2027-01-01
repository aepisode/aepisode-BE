package org.sopt.aepisode.script.infrastructure.openai;

import java.util.List;
import org.sopt.aepisode.child.domain.Gender;
import org.sopt.aepisode.script.config.ScriptProperties;
import org.sopt.aepisode.script.config.ScriptProperties.AiModel;
import org.sopt.aepisode.script.domain.ScriptContent;
import org.sopt.aepisode.script.service.ScriptPrompt;
import org.sopt.aepisode.script.service.ScriptWriter;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Component;

@Component
class OpenAiScriptWriter implements ScriptWriter {

	private static final String INPUT_PLACEHOLDER = "{input}";

	private final OpenAiTextClient client;
	private final AiModel model;
	private final String writePrompt = PromptFiles.read("write.txt");
	private final String reviewPrompt = PromptFiles.read("review.txt");

	OpenAiScriptWriter(OpenAiTextClient client, ScriptProperties properties) {
		this.client = client;
		this.model = properties.writer();
	}

	@Override
	public String write(ScriptPrompt prompt) {
		return client.call(model, List.of(new UserMessage(writeMessage(prompt))));
	}

	@Override
	public ScriptContent review(ScriptPrompt prompt, String draft) {
		// 검수 프롬프트가 "방금 쓴 대본"을 가리키므로 앞의 대화를 함께 보낸다.
		String reviewed = client.call(model, List.of(
				new UserMessage(writeMessage(prompt)),
				new AssistantMessage(draft),
				new UserMessage(reviewPrompt)
		));
		return ScriptContentValidator.validate(client.parse(reviewed, ScriptContent.class), prompt.ageGroup());
	}

	private String writeMessage(ScriptPrompt prompt) {
		String gender = prompt.gender() == Gender.FEMALE ? "여자아이" : "남자아이";
		String input = "주인공: %s, 만 %d세(ageGroup은 %s), %s\n고민: %s".formatted(
				prompt.childName(), prompt.age(), prompt.ageGroup(), gender, prompt.worry());
		return writePrompt.replace(INPUT_PLACEHOLDER, input);
	}
}
