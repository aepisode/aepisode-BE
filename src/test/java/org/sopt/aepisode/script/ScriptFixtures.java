package org.sopt.aepisode.script;

import java.util.List;
import org.sopt.aepisode.script.domain.ScriptContent;
import org.sopt.aepisode.script.domain.ScriptContent.Character;
import org.sopt.aepisode.script.domain.ScriptContent.Choice;
import org.sopt.aepisode.script.domain.ScriptContent.Line;
import org.sopt.aepisode.script.domain.ScriptContent.Option;
import org.sopt.aepisode.script.domain.ScriptContent.ParentGuide;
import org.sopt.aepisode.script.domain.ScriptContent.Place;
import org.sopt.aepisode.script.domain.ScriptContent.Scene;

public final class ScriptFixtures {

	private ScriptFixtures() {
	}

	public static ScriptContent content() {
		return new ScriptContent(
				"솔이와 톡 쏘는 치약",
				"4-5",
				List.of(new Character("sol", "솔이", "main", "4세 여자아이, 노란 잠옷")),
				List.of(new Place("bathroom", "욕실", "하얀 세면대")),
				List.of(scene("c1"), scene("c2"), scene("c3"), scene("c4"), scene("c5")),
				new Choice("{아이이름}라면 어떻게 할래?", List.of(
						option("이를 닦아요", true, "a1", "a2"),
						option("그냥 자요", false, "b1", "b2"))),
				"자기 전에 이를 닦을래"
		);
	}

	public static Scene scene(String id) {
		return new Scene(id, "bathroom", List.of("sol"), List.of(
				new Line("narrator", "normal", id + " 장면이에요."),
				new Line("sol", "happy", "치카치카!")), id + " 그림 설명");
	}

	public static Option option(String label, boolean desirable, String firstScene, String secondScene) {
		return new Option(label, desirable, List.of(scene(firstScene), scene(secondScene)),
				new ParentGuide(label + " 질문", label + " 놀이"));
	}
}
