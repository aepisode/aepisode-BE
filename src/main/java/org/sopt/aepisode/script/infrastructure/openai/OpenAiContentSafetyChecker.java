package org.sopt.aepisode.script.infrastructure.openai;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.sopt.aepisode.script.config.ScriptProperties;
import org.sopt.aepisode.script.config.ScriptProperties.AiModel;
import org.sopt.aepisode.script.domain.ScriptContent;
import org.sopt.aepisode.script.exception.ScriptAiException;
import org.sopt.aepisode.script.service.ContentSafetyChecker;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Component;

@Component
class OpenAiContentSafetyChecker implements ContentSafetyChecker {

	private final OpenAiTextClient client;
	private final AiModel model;
	private final String worryPrompt = PromptFiles.read("check-worry.txt");
	private final String scriptPrompt = PromptFiles.read("check-script.txt");

	OpenAiContentSafetyChecker(OpenAiTextClient client, ScriptProperties properties) {
		this.client = client;
		this.model = properties.safety();
	}

	private record SafetyResult(Boolean safe) {
	}

	@Override
	public boolean isSafeWorry(String worry) {
		return check(worryPrompt, worry);
	}

	@Override
	public boolean isSafeScript(ScriptContent content) {
		return check(scriptPrompt, readableText(content));
	}

	private boolean check(String prompt, String text) {
		String answer = client.call(model, List.of(new SystemMessage(prompt), new UserMessage(text)));
		Boolean safe = client.parse(answer, SafetyResult.class).safe();
		// 답이 빠졌으면 안전하다고 보지 않고 확인 실패로 처리한다.
		if (safe == null) {
			throw new ScriptAiException("안전 확인 결과가 없음", true);
		}
		return safe;
	}

	// 아이와 부모가 보는 글과, 그림이 될 장면 설명을 확인한다.
	private String readableText(ScriptContent content) {
		Stream<String> options = content.choice().options().stream().flatMap(option -> Stream.concat(
				Stream.of(option.label(), option.parentGuide().question(), option.parentGuide().activity()),
				sceneTexts(option.scenes())));
		// 인물 이름은 화면에 나오고, 생김새와 장소 모습은 그림을 만들 때 쓴다.
		Stream<String> characters = content.characters().stream()
				.flatMap(character -> Stream.of(character.name(), character.look()));
		Stream<String> places = content.places().stream().flatMap(place -> Stream.of(place.name(), place.look()));
		return Stream.of(Stream.of(content.title(), content.promise()), characters, places, sceneTexts(content.scenes()), options)
				.flatMap(texts -> texts)
				.collect(Collectors.joining("\n"));
	}

	private Stream<String> sceneTexts(List<ScriptContent.Scene> scenes) {
		return scenes.stream().flatMap(scene -> Stream.concat(
				scene.lines().stream().map(ScriptContent.Line::text), Stream.of(scene.imagePrompt())));
	}
}
