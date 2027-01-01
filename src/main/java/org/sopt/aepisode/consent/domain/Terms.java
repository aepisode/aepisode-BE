package org.sopt.aepisode.consent.domain;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

// 지금 적용 중인 약관. 적은 순서대로 앱에 보여 준다.
// 약관이 바뀌면 version과 함께 id도 새 번호로 바꾼다. 그래야 예전 약관을 보고 보낸 동의를 구분할 수 있다.
@Getter
@RequiredArgsConstructor
public enum Terms {
	SERVICE(1, "서비스 이용약관", "1.0", true, ConsentPurpose.SERVICE),
	GUARDIAN_PRIVACY(2, "보호자 개인정보 수집 및 이용", "1.0", true, ConsentPurpose.GUARDIAN_PRIVACY),
	CHILD_PRIVACY(3, "아동 개인정보 수집 및 이용", "1.0", true, ConsentPurpose.CHILD_PRIVACY),
	EXTERNAL_AI(4, "외부 AI 서비스 정보 전송", "1.0", true, ConsentPurpose.EXTERNAL_AI),
	MARKETING(5, "마케팅 정보 수신", "1.0", false, ConsentPurpose.MARKETING),
	// 보여 주기만 하고 동의는 받지 않으므로 동의 종류가 없다.
	PRIVACY_POLICY(6, "개인정보 처리방침", "1.0", false, null);

	// TODO: 기획에서 약관별 노션 주소를 정하면 약관마다 실제 주소를 넣는다. 지금은 모두 같은 임시 주소를 준다.
	private static final String PENDING_DETAIL_URL = "https://www.notion.so";

	private final long id;
	private final String title;
	private final String version;
	private final boolean required;
	private final ConsentPurpose purpose;

	public String getDetailUrl() {
		return PENDING_DETAIL_URL;
	}

	public boolean isAgreeable() {
		return purpose != null;
	}

	public static Optional<Terms> findById(long id) {
		return Arrays.stream(values()).filter(terms -> terms.id == id).findFirst();
	}

	public static List<Terms> requiredTerms() {
		return Arrays.stream(values()).filter(Terms::isRequired).toList();
	}
}
