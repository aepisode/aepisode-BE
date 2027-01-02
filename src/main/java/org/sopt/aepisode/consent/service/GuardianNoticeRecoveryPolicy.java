package org.sopt.aepisode.consent.service;

import java.time.Duration;
import java.time.LocalDateTime;

public final class GuardianNoticeRecoveryPolicy {

    // 메일 요청은 연결 3초, 응답 5초 안에 끝난다. 1분이 지났으면 앞선 시도가 아직 진행 중일 수 없다.
    private static final Duration RETRY_INTERVAL = Duration.ofMinutes(1);

    // Resend는 멱등키를 24시간 보관한다. 지난 키를 쓰면 메일이 또 갈 수 있어 1시간 여유를 둔다.
    private static final Duration KEY_REUSE_PERIOD = Duration.ofHours(23);

    private GuardianNoticeRecoveryPolicy() {
    }

    public static boolean canRetry(LocalDateTime lastAttemptedAt, LocalDateTime now) {
        return !now.isBefore(lastAttemptedAt.plus(RETRY_INTERVAL));
    }

    public static boolean canReuseKey(LocalDateTime firstAttemptedAt, LocalDateTime now) {
        return now.isBefore(firstAttemptedAt.plus(KEY_REUSE_PERIOD));
    }
}
