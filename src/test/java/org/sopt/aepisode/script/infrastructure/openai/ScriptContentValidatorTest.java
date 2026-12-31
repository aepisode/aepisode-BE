package org.sopt.aepisode.script.infrastructure.openai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.sopt.aepisode.script.ScriptFixtures;
import org.sopt.aepisode.script.domain.ScriptContent;
import org.sopt.aepisode.script.domain.ScriptContent.Choice;
import org.sopt.aepisode.script.domain.ScriptContent.Line;
import org.sopt.aepisode.script.domain.ScriptContent.Option;
import org.sopt.aepisode.script.domain.ScriptContent.Scene;
import org.sopt.aepisode.script.exception.ScriptAiException;

class ScriptContentValidatorTest {

	private static final ScriptContent VALID = ScriptFixtures.content();

	@Test
	void 형식이_맞으면_나이대와_질문을_서버_값으로_맞춘다() {
		ScriptContent changed = withChoice(new Choice("솔이라면 어떻게 할까?", VALID.choice().options()));

		ScriptContent result = ScriptContentValidator.validate(changed, "6-7");

		assertThat(result.ageGroup()).isEqualTo("6-7");
		assertThat(result.choice().question()).isEqualTo("{아이이름}라면 어떻게 할래?");
		assertThat(result.scenes()).isEqualTo(VALID.scenes());
	}

	@ParameterizedTest
	@MethodSource("invalidContents")
	void 형식이_틀리면_다시_시도할_수_있는_오류로_거부한다(ScriptContent content) {
		assertThatThrownBy(() -> ScriptContentValidator.validate(content, "4-5"))
				.isInstanceOfSatisfying(ScriptAiException.class,
						exception -> assertThat(exception.isRetryable()).isTrue());
	}

	static Stream<ScriptContent> invalidContents() {
		List<Scene> scenes = VALID.scenes();
		Option good = VALID.choice().options().get(0);
		Option bad = VALID.choice().options().get(1);
		return Stream.of(
				null,
				new ScriptContent(" ", "4-5", VALID.characters(), VALID.places(), scenes, VALID.choice(), "약속"),
				new ScriptContent("제목", "4-5", null, VALID.places(), scenes, VALID.choice(), "약속"),
				withScenes(scenes.subList(0, 4)),
				withScenes(List.of(scenes.get(1), scenes.get(0), scenes.get(2), scenes.get(3), scenes.get(4))),
				withFirstScene(new Scene("c1", "moon", List.of("sol"), scenes.get(0).lines(), "그림")),
				withFirstScene(new Scene("c1", "bathroom", List.of("ghost"), scenes.get(0).lines(), "그림")),
				withFirstScene(new Scene("c1", "bathroom", List.of("sol"), List.of(), "그림")),
				withFirstScene(new Scene("c1", "bathroom", List.of("sol"),
						List.of(new Line("ghost", "normal", "안녕")), "그림")),
				withFirstScene(new Scene("c1", "bathroom", List.of("sol"),
						List.of(new Line("sol", "angry", "안녕")), "그림")),
				withChoice(null),
				withChoice(new Choice("질문", List.of(good))),
				withChoice(new Choice("질문", List.of(good,
						new Option(bad.label(), true, bad.scenes(), bad.parentGuide())))),
				withChoice(new Choice("질문", List.of(
						new Option(good.label(), false, good.scenes(), good.parentGuide()),
						new Option(bad.label(), true, bad.scenes(), bad.parentGuide())))),
				withChoice(new Choice("질문", List.of(good, new Option(bad.label(), false, bad.scenes(), null)))),
				withChoice(new Choice("질문", List.of(bad, good)))
		);
	}

	private static ScriptContent withFirstScene(Scene scene) {
		List<Scene> scenes = VALID.scenes();
		return withScenes(List.of(scene, scenes.get(1), scenes.get(2), scenes.get(3), scenes.get(4)));
	}

	private static ScriptContent withScenes(List<Scene> scenes) {
		return new ScriptContent(VALID.title(), VALID.ageGroup(), VALID.characters(), VALID.places(), scenes,
				VALID.choice(), VALID.promise());
	}

	private static ScriptContent withChoice(Choice choice) {
		return new ScriptContent(VALID.title(), VALID.ageGroup(), VALID.characters(), VALID.places(), VALID.scenes(),
				choice, VALID.promise());
	}
}
