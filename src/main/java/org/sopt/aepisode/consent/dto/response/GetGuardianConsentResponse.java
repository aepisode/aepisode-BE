package org.sopt.aepisode.consent.dto.response;

import java.time.OffsetDateTime;

public record GetGuardianConsentResponse(
        SendStatus sendStatus,
        String email,
        OffsetDateTime sentAt,
        boolean replied,
        OffsetDateTime repliedAt
) {
    public enum SendStatus {
        NONE,
        SENT,
        FAILED
    }
}
