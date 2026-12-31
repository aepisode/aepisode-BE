package org.sopt.aepisode.consent.service;

import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GuardianConsentEmailResendPolicyTest {

    private static final OffsetDateTime SENT_AT =
            OffsetDateTime.parse("2026-12-31T15:30:00+09:00");

    @Test
    void 발송에_성공하면_1분_뒤부터_재발송할_수_있다() {
        assertThat(GuardianConsentEmailResendPolicy.resendAvailableAt(SENT_AT))
                .isEqualTo(OffsetDateTime.parse("2026-12-31T15:31:00+09:00"));
    }

    @Test
    void 발송한_지_1분이_되기_직전에는_재발송할_수_없다() {
        var now = SENT_AT.plusMinutes(1).minusNanos(1);

        assertThat(GuardianConsentEmailResendPolicy.canResend(SENT_AT, now)).isFalse();
    }

    @Test
    void 발송한_지_정확히_1분이면_재발송할_수_있다() {
        var now = SENT_AT.plusMinutes(1);

        assertThat(GuardianConsentEmailResendPolicy.canResend(SENT_AT, now)).isTrue();
    }
}
