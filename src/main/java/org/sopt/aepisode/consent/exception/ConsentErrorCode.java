package org.sopt.aepisode.consent.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.global.exception.ErrorCode;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ConsentErrorCode implements ErrorCode {
	EXTERNAL_AI_CONSENT_REQUIRED(HttpStatus.FORBIDDEN, "CONSENT_403_001", "외부 AI 서비스 정보 전송 동의가 필요합니다.");

	private final HttpStatus httpStatus;
	private final String code;
	private final String message;
}
