package org.sopt.aepisode.script.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.script.exception.ScriptErrorCode;

class WorryValidatorTest {

	@ParameterizedTest
	@ValueSource(strings = {"", "     ", "양 치 싫 어", "\u3000\u00a0양치싫어"})
	void 공백을_빼고_5자보다_짧으면_거부한다(String worry) {
		assertRejected(worry, ScriptErrorCode.INVALID_WORRY_LENGTH);
	}

	@Test
	void 글자_수는_5자와_300자까지_통과하고_301자는_거부한다() {
		assertThatCode(() -> WorryValidator.validate("양치싫어해")).doesNotThrowAnyException();
		assertThatCode(() -> WorryValidator.validate("가".repeat(300))).doesNotThrowAnyException();
		assertRejected("가".repeat(301), ScriptErrorCode.INVALID_WORRY_LENGTH);
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"010-1234-5678", "01012345678", "010 1234 5678", "010.123.4567", "02-123-4567", "031-123-4567",
			"070-1234-5678", "+82 10-1234-5678", "+82-2-123-4567", "(02) 123-4567", "０１０-１２３４-５６７８"
	})
	void 전화번호가_있으면_거부한다(String phoneNumber) {
		assertRejected("연락 주세요 " + phoneNumber + " 양치를 싫어해요", ScriptErrorCode.PHONE_NUMBER_INCLUDED);
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"2021년 5월에 태어났고 10시 30분에 자요", "간식을 100개 먹고 20분 동안 울어요",
			"2026-12-31부터 어린이집에 가기 싫어해요", "하루에 30000원짜리 장난감을 사 달래요"
	})
	void 전화번호가_아닌_숫자는_통과한다(String worry) {
		assertThatCode(() -> WorryValidator.validate(worry)).doesNotThrowAnyException();
	}

	private void assertRejected(String worry, ScriptErrorCode errorCode) {
		assertThatThrownBy(() -> WorryValidator.validate(worry))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode())
								.isEqualTo(errorCode));
	}
}
