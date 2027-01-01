package org.sopt.aepisode.script.domain;

import java.util.List;

// AI가 쓴 대본 전체. script.content에 이 모양 그대로 저장하고, 그림과 음성을 만들 때도 쓴다.
public record ScriptContent(
		String title,
		String ageGroup,
		List<Character> characters,
		List<Place> places,
		List<Scene> scenes,
		Choice choice,
		String promise
) {

	public static final String NARRATOR = "narrator";

	public record Character(String id, String name, String role, String look) {
	}

	public record Place(String id, String name, String look) {
	}

	public record Scene(String id, String place, List<String> characters, List<Line> lines, String imagePrompt) {
	}

	public record Line(String speaker, String emotion, String text) {
	}

	public record Choice(String question, List<Option> options) {
	}

	public record Option(String label, Boolean desirable, List<Scene> scenes, ParentGuide parentGuide) {
	}

	public record ParentGuide(String question, String activity) {
	}
}
