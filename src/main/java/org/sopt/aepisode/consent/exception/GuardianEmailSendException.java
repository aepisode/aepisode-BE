package org.sopt.aepisode.consent.exception;

import org.sopt.aepisode.global.exception.BusinessException;

public class GuardianEmailSendException extends BusinessException {

    public enum Outcome {
        REJECTED,
        UNKNOWN,
        // 같은 멱등키로 다른 내용을 보냈다. 앞선 발송의 결과는 이 키로 더 확인할 수 없다.
        CONTENT_MISMATCH
    }

    private final Outcome outcome;

    public GuardianEmailSendException(Outcome outcome) {
        super(ConsentErrorCode.EMAIL_SEND_FAILED);
        this.outcome = outcome;
    }

    public Outcome getOutcome() {
        return outcome;
    }
}
