package org.sopt.aepisode.script.infrastructure.openai;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.sopt.aepisode.script.domain.ScriptContent;
import org.sopt.aepisode.script.domain.ScriptContent.Choice;
import org.sopt.aepisode.script.domain.ScriptContent.Line;
import org.sopt.aepisode.script.domain.ScriptContent.Option;
import org.sopt.aepisode.script.domain.ScriptContent.ParentGuide;
import org.sopt.aepisode.script.domain.ScriptContent.Scene;
import org.sopt.aepisode.script.exception.ScriptAiException;

// AI 응답을 그대로 믿지 않고, 화면과 그림, 음성이 쓰는 값이 모두 맞는지 확인한다.
final class ScriptContentValidator {

	private static final List<String> COMMON_SCENES = List.of("c1", "c2", "c3", "c4", "c5");
	private static final List<List<String>> OPTION_SCENES = List.of(List.of("a1", "a2"), List.of("b1", "b2"));
	// 프롬프트가 첫 번째 선택지를 고민을 해결하는 행동으로 정한다.
	private static final int DESIRABLE_INDEX = 0;
	private static final Set<String> EMOTIONS = Set.of("normal", "happy", "sad");
	private static final String MAIN_ROLE = "main";
	// 앱이 {아이이름}을 채워 보여주는 고정 문장이다.
	private static final String QUESTION = "{아이이름}라면 어떻게 할래?";

	private ScriptContentValidator() {
	}

	static ScriptContent validate(ScriptContent content, String ageGroup) {
		check(content != null && hasText(content.title()) && hasText(content.promise()), "제목 또는 약속");
		check(isFilled(content.characters()) && content.characters().stream()
				.allMatch(character -> hasText(character.id()) && hasText(character.name()) && hasText(character.look())
						&& !ScriptContent.NARRATOR.equals(character.id())), "인물");
		check(content.characters().stream().filter(character -> MAIN_ROLE.equals(character.role())).count() == 1, "주인공");
		check(isFilled(content.places()) && content.places().stream()
				.allMatch(place -> hasText(place.id()) && hasText(place.name()) && hasText(place.look())), "장소");
		Set<String> characterIds = content.characters().stream()
				.map(ScriptContent.Character::id).collect(Collectors.toSet());
		Set<String> placeIds = content.places().stream().map(ScriptContent.Place::id).collect(Collectors.toSet());
		check(characterIds.size() == content.characters().size() && placeIds.size() == content.places().size(),
				"겹치는 id");

		checkScenes(content.scenes(), COMMON_SCENES, characterIds, placeIds);
		check(content.choice() != null && isFilled(content.choice().options())
				&& content.choice().options().size() == OPTION_SCENES.size(), "선택지 개수");
		List<Option> options = content.choice().options();
		for (int index = 0; index < options.size(); index++) {
			Option option = options.get(index);
			check(hasText(option.label()) && Boolean.valueOf(index == DESIRABLE_INDEX).equals(option.desirable())
					&& hasGuide(option.parentGuide()), "선택지");
			checkScenes(option.scenes(), OPTION_SCENES.get(index), characterIds, placeIds);
		}

		// 고정된 값은 AI가 조금 다르게 써도 실패로 보지 않고 서버 값으로 맞춘다.
		return new ScriptContent(content.title(), ageGroup, content.characters(), content.places(),
				content.scenes(), new Choice(QUESTION, options), content.promise());
	}

	private static void checkScenes(
			List<Scene> scenes, List<String> expectedIds, Set<String> characterIds, Set<String> placeIds) {
		check(isFilled(scenes) && scenes.stream().map(Scene::id).toList().equals(expectedIds), "장면 순서");
		for (Scene scene : scenes) {
			check(placeIds.contains(scene.place()) && hasText(scene.imagePrompt()), "장면 장소 또는 그림 설명");
			check(scene.characters() != null && characterIds.containsAll(scene.characters()), "장면 인물");
			check(isFilled(scene.lines()), "장면 문장");
			for (Line line : scene.lines()) {
				check(hasText(line.text()) && EMOTIONS.contains(String.valueOf(line.emotion()))
						&& (ScriptContent.NARRATOR.equals(line.speaker()) || characterIds.contains(line.speaker())), "문장");
			}
		}
	}

	private static boolean hasGuide(ParentGuide guide) {
		return guide != null && hasText(guide.question()) && hasText(guide.activity());
	}

	private static boolean hasText(String text) {
		return text != null && !text.isBlank();
	}

	private static boolean isFilled(List<?> list) {
		return list != null && !list.isEmpty() && list.stream().allMatch(Objects::nonNull);
	}

	private static void check(boolean valid, String part) {
		if (!valid) {
			throw new ScriptAiException("AI 대본 형식이 틀림: " + part, true);
		}
	}
}
