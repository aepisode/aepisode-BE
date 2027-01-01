package org.sopt.aepisode.consent.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.global.exception.ErrorCode;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ConsentErrorCode implements ErrorCode {
    REQUIRED_TERMS_NOT_AGREED(HttpStatus.BAD_REQUEST, "CONSENT_400_001", "필수 약관에 모두 동의해 주세요."),
    INVALID_EMAIL(HttpStatus.BAD_REQUEST, "CONSENT_400_002", "올바른 이메일 주소를 입력해 주세요."),
    LEGAL_GUARDIAN_CONFIRMATION_REQUIRED(HttpStatus.BAD_REQUEST, "CONSENT_400_003", "법정대리인 확인이 필요합니다."),
    EXTERNAL_AI_CONSENT_REQUIRED(HttpStatus.FORBIDDEN, "CONSENT_403_001", "외부 AI 서비스 정보 전송 동의가 필요합니다."),
    REQUIRED_TERMS_NOT_COMPLETED(HttpStatus.CONFLICT, "CONSENT_409_001", "약관 동의를 먼저 진행해 주세요."),
    TERMS_CHANGED(HttpStatus.CONFLICT, "TERMS_409_001", "약관이 변경되었습니다. 다시 확인해 주세요."),
    EMAIL_RESEND_TOO_SOON(HttpStatus.TOO_MANY_REQUESTS, "CONSENT_429_001", "잠시 후 다시 보내 주세요."),
    EMAIL_SEND_FAILED(HttpStatus.BAD_GATEWAY, "CONSENT_502_001", "메일을 보내지 못했습니다.");

    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
