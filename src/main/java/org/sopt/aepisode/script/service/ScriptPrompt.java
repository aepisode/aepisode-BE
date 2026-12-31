package org.sopt.aepisode.script.service;

import java.time.YearMonth;
import org.sopt.aepisode.child.domain.Gender;
import org.sopt.aepisode.child.service.ChildProfile;

public record ScriptPrompt(String childName, int age, Gender gender, String worry) {

	private static final int YOUNGER_GROUP_MAX_AGE = 5;

	public static ScriptPrompt of(ChildProfile child, String worry, YearMonth now) {
		return new ScriptPrompt(child.nickname(), child.ageAt(now), child.gender(), worry);
	}

	public String ageGroup() {
		return age <= YOUNGER_GROUP_MAX_AGE ? "4-5" : "6-7";
	}
}
