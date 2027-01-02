package org.sopt.aepisode.consent.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class GuardianNoticeRecoveryPolicyTest {

    private static final LocalDateTime ATTEMPTED_AT = LocalDateTime.parse("2027-01-01T15:30:00");

    @Test
    void 마지막_시도부터_1분이_되기_직전에는_다시_시도할_수_없다() {
        var now = ATTEMPTED_AT.plusMinutes(1).minusNanos(1);

        assertThat(GuardianNoticeRecoveryPolicy.canRetry(ATTEMPTED_AT, now)).isFalse();
    }

    @Test
    void 마지막_시도부터_정확히_1분이면_다시_시도할_수_있다() {
        var now = ATTEMPTED_AT.plusMinutes(1);

        assertThat(GuardianNoticeRecoveryPolicy.canRetry(ATTEMPTED_AT, now)).isTrue();
    }

    @Test
    void 첫_시도부터_23시간이_되기_직전에는_멱등키를_다시_쓸_수_있다() {
        var now = ATTEMPTED_AT.plusHours(23).minusNanos(1);

        assertThat(GuardianNoticeRecoveryPolicy.canReuseKey(ATTEMPTED_AT, now)).isTrue();
    }

    @Test
    void 첫_시도부터_정확히_23시간이면_멱등키를_다시_쓸_수_없다() {
        var now = ATTEMPTED_AT.plusHours(23);

        assertThat(GuardianNoticeRecoveryPolicy.canReuseKey(ATTEMPTED_AT, now)).isFalse();
    }
}
