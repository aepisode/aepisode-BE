package org.sopt.aepisode.child.service;

import java.time.YearMonth;
import org.sopt.aepisode.child.domain.Gender;

public record ChildProfile(String nickname, YearMonth birthMonth, Gender gender) {

	// 생일은 받지 않으므로 태어난 달이 되면 한 살을 더한다.
	public int ageAt(YearMonth month) {
		int years = month.getYear() - birthMonth.getYear();
		return month.getMonthValue() < birthMonth.getMonthValue() ? years - 1 : years;
	}
}
