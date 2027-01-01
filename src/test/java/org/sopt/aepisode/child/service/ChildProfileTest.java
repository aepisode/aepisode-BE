package org.sopt.aepisode.child.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.YearMonth;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.sopt.aepisode.child.domain.Gender;
import org.sopt.aepisode.script.service.ScriptPrompt;

class ChildProfileTest {

	@ParameterizedTest
	@CsvSource({"2027-04,5,4-5", "2027-05,6,6-7", "2026-12,5,4-5", "2028-05,7,6-7"})
	void 태어난_달이_되면_나이가_늘고_나이대가_정해진다(YearMonth now, int age, String ageGroup) {
		ChildProfile child = new ChildProfile("솔이", YearMonth.of(2021, 5), Gender.FEMALE);

		ScriptPrompt prompt = ScriptPrompt.of(child, "양치를 싫어해요", now);

		assertThat(prompt.age()).isEqualTo(age);
		assertThat(prompt.ageGroup()).isEqualTo(ageGroup);
	}
}
