package org.sopt.aepisode.consent.exception;

import org.sopt.aepisode.global.exception.BusinessException;

public class GuardianEmailSendException extends BusinessException {

    public enum Outcome {
        REJECTED,
        UNKNOWN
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
