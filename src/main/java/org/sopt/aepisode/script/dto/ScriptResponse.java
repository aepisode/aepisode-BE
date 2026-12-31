package org.sopt.aepisode.script.dto;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.sopt.aepisode.script.domain.Script;
import org.sopt.aepisode.script.domain.ScriptContent;
import org.sopt.aepisode.script.domain.ScriptFailReason;
import org.sopt.aepisode.script.domain.ScriptStatus;

public record ScriptResponse(
		Long scriptId,
		ScriptStatus status,
		String worry,
		String title,
		List<SceneResponse> scenes,
		List<ChoiceResponse> choices,
		boolean edited,
		boolean regenerable,
		ScriptFailReason failReason
) {

	private static final String NARRATOR_NAME = "내레이터";
	private static final List<String> CHOICE_IDS = List.of("A", "B");

	public record SceneResponse(String sceneId, List<LineResponse> lines) {
	}

	public record LineResponse(String lineId, String speaker, String text) {
	}

	public record ChoiceResponse(String choiceId, String label, boolean desirable, List<SceneResponse> scenes) {
	}

	public static ScriptResponse from(Script script) {
		ScriptContent content = script.getContent();
		return new ScriptResponse(
				script.getId(),
				script.getStatus(),
				script.getWorry(),
				script.getTitle(),
				content == null ? null : toScenes(content.scenes(), speakerNames(content)),
				content == null ? null : toChoices(content),
				script.isEdited(),
				script.isRegenerable(),
				script.getFailReason()
		);
	}

	private static Map<String, String> speakerNames(ScriptContent content) {
		Map<String, String> names = content.characters().stream()
				.collect(Collectors.toMap(ScriptContent.Character::id, ScriptContent.Character::name));
		names.put(ScriptContent.NARRATOR, NARRATOR_NAME);
		return names;
	}

	private static List<ChoiceResponse> toChoices(ScriptContent content) {
		Map<String, String> names = speakerNames(content);
		List<ScriptContent.Option> options = content.choice().options();
		return IntStream.range(0, options.size())
				.mapToObj(index -> {
					ScriptContent.Option option = options.get(index);
					return new ChoiceResponse(
							CHOICE_IDS.get(index), option.label(), option.desirable(), toScenes(option.scenes(), names));
				})
				.toList();
	}

	private static List<SceneResponse> toScenes(List<ScriptContent.Scene> scenes, Map<String, String> names) {
		return scenes.stream()
				.map(scene -> new SceneResponse(scene.id(), toLines(scene, names)))
				.toList();
	}

	private static List<LineResponse> toLines(ScriptContent.Scene scene, Map<String, String> names) {
		List<ScriptContent.Line> lines = scene.lines();
		return IntStream.range(0, lines.size())
				.mapToObj(index -> new LineResponse(
						scene.id() + "-" + (index + 1),
						names.get(lines.get(index).speaker()),
						lines.get(index).text()
				))
				.toList();
	}
}
