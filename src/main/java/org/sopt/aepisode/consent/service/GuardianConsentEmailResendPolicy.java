package org.sopt.aepisode.consent.service;

import java.time.OffsetDateTime;

public final class GuardianConsentEmailResendPolicy {

    private GuardianConsentEmailResendPolicy() {
    }

    public static OffsetDateTime resendAvailableAt(OffsetDateTime lastSentAt) {
        return lastSentAt.plusMinutes(1);
    }

    public static boolean canResend(OffsetDateTime lastSentAt, OffsetDateTime now) {
        return !now.isBefore(resendAvailableAt(lastSentAt));
    }
}
