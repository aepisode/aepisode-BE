package org.sopt.aepisode.consent.dto.response;

import java.time.OffsetDateTime;

public record SendGuardianConsentEmailResponse(
        String sendStatus,
        OffsetDateTime sentAt,
        OffsetDateTime resendAvailableAt,
        String onboardingStep
) {
    public static SendGuardianConsentEmailResponse sent(
            OffsetDateTime sentAt,
            OffsetDateTime resendAvailableAt
    ) {
        return new SendGuardianConsentEmailResponse("SENT", sentAt, resendAvailableAt, "CHILD");
    }
}
