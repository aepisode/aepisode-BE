package org.sopt.aepisode.consent.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.sopt.aepisode.consent.domain.GuardianNotice;
import org.sopt.aepisode.consent.domain.GuardianNoticeStatus;
import org.sopt.aepisode.consent.exception.ConsentErrorCode;
import org.sopt.aepisode.consent.repository.GuardianNoticeRepository;
import org.sopt.aepisode.global.exception.BusinessException;

@ExtendWith(MockitoExtension.class)
class GuardianConsentEmailResendGuardTest {

    private static final Long GUARDIAN_ID = 1L;
    private static final OffsetDateTime SENT_AT =
            OffsetDateTime.parse("2026-12-31T15:00:00+09:00");

    @Mock
    private GuardianNoticeRepository repository;

    @InjectMocks
    private GuardianConsentEmailResendGuard guard;

    @Test
    void 발송_성공_기록이_없으면_발송을_허용한다() {
        when(repository.findFirstByGuardianIdAndStatusOrderBySentAtDescIdDesc(
                GUARDIAN_ID, GuardianNoticeStatus.SENT))
                .thenReturn(Optional.empty());

        assertThatCode(() -> guard.checkResendAllowed(GUARDIAN_ID, SENT_AT))
                .doesNotThrowAnyException();
    }

    @Test
    void 마지막_발송_성공_후_1분이_지나지_않으면_재발송_제한_오류를_반환한다() {
        givenLastSuccessfulNotice();

        assertThatThrownBy(() -> guard.checkResendAllowed(GUARDIAN_ID, SENT_AT.plusSeconds(59)))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.getErrorCode())
                                .isEqualTo(ConsentErrorCode.EMAIL_RESEND_TOO_SOON));
    }

    @Test
    void 마지막_발송_성공_후_정확히_1분이면_재발송을_허용한다() {
        givenLastSuccessfulNotice();

        assertThatCode(() -> guard.checkResendAllowed(GUARDIAN_ID, SENT_AT.plusMinutes(1)))
                .doesNotThrowAnyException();
    }

    private void givenLastSuccessfulNotice() {
        GuardianNotice notice = GuardianNotice.sent(
                GUARDIAN_ID, "parent@example.com", SENT_AT.minusMinutes(2), SENT_AT);

        when(repository.findFirstByGuardianIdAndStatusOrderBySentAtDescIdDesc(
                GUARDIAN_ID, GuardianNoticeStatus.SENT))
                .thenReturn(Optional.of(notice));
    }
}
