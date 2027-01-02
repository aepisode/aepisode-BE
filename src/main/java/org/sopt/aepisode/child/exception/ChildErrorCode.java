package org.sopt.aepisode.child.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.global.exception.ErrorCode;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ChildErrorCode implements ErrorCode {
	CHILD_NOT_FOUND(HttpStatus.NOT_FOUND, "CHILD_404_001", "등록된 아이 정보가 없습니다."),
	CHILD_ALREADY_REGISTERED(HttpStatus.CONFLICT, "CHILD_409_001", "아이는 1명만 등록할 수 있습니다."),
	GUARDIAN_CONSENT_NOT_COMPLETED(HttpStatus.CONFLICT, "CHILD_409_002", "보호자 동의를 먼저 진행해 주세요.");

	private final HttpStatus httpStatus;
	private final String code;
	private final String message;
}
