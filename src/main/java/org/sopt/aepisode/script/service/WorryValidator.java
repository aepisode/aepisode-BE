package org.sopt.aepisode.script.service;

import java.text.Normalizer;
import java.util.regex.Pattern;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.script.exception.ScriptErrorCode;

final class WorryValidator {

	private static final int MIN_LENGTH_WITHOUT_SPACES = 5;
	private static final int MAX_LENGTH = 300;
	// 휴대전화, 지역번호, 070 같은 번호. 사이에 빈칸, 점, 줄표가 있어도 찾는다.
	private static final Pattern PHONE_NUMBER = Pattern.compile(
			"(?<!\\d)(?:\\+?82[\\s.)-]*\\(?0?|\\(?0)(?:1[016789]|2|[3-6]\\d|70|50\\d?)[\\s.)-]*\\d{3,4}[\\s.-]*\\d{4}(?!\\d)");

	private WorryValidator() {
	}

	// 화면에 보이지 않는 NUL 문자는 PostgreSQL에 저장할 수 없어서 지운다.
	static String removeNul(String worry) {
		return worry.replace("\u0000", "");
	}

	static void validate(String worry) {
		long lengthWithoutSpaces = worry.codePoints()
				.filter(character -> !Character.isWhitespace(character) && !Character.isSpaceChar(character))
				.count();
		if (lengthWithoutSpaces < MIN_LENGTH_WITHOUT_SPACES
				|| worry.codePointCount(0, worry.length()) > MAX_LENGTH) {
			throw new BusinessException(ScriptErrorCode.INVALID_WORRY_LENGTH);
		}
		// 전각 숫자(０１０)로 적은 번호도 찾도록 보통 숫자로 바꾼 뒤 확인한다.
		if (PHONE_NUMBER.matcher(Normalizer.normalize(worry, Normalizer.Form.NFKC)).find()) {
			throw new BusinessException(ScriptErrorCode.PHONE_NUMBER_INCLUDED);
		}
	}
}
