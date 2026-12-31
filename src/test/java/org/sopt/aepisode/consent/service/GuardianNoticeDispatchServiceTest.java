package org.sopt.aepisode.consent.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.sopt.aepisode.consent.exception.GuardianEmailSendException;
import org.sopt.aepisode.consent.exception.GuardianEmailSendException.Outcome;
import org.sopt.aepisode.consent.infrastructure.resend.ResendEmailClient;

@ExtendWith(MockitoExtension.class)
class GuardianNoticeDispatchServiceTest {

    private static final Long GUARDIAN_ID = 1L;
    private static final Long NOTICE_ID = 42L;
    private static final String EMAIL = "parent@example.com";
    private static final String SUBJECT = "테스트 제목";
    private static final String TEXT = "테스트 본문";
    private static final String KEY = "test/guardian-notice/42";
    private static final OffsetDateTime CHECKED_AT =
            OffsetDateTime.parse("2026-12-31T15:00:00+09:00");

    @Mock
    private GuardianNoticePreparationService preparationService;

    @Mock
    private ResendEmailClient emailClient;

    @Mock
    private GuardianNoticeResultService resultService;

    private GuardianNoticeDispatchService service;

    @BeforeEach
    void setUp() {
        service = new GuardianNoticeDispatchService(
                preparationService, emailClient, resultService, "test");
        when(preparationService.prepare(GUARDIAN_ID, EMAIL, CHECKED_AT)).thenReturn(NOTICE_ID);
    }

    @Test
    void 발송이_접수되면_저장된_성공_시각을_기준으로_재발송_가능_시각을_반환한다() {
        OffsetDateTime recordedAt = CHECKED_AT.plusSeconds(3);
        when(emailClient.send(KEY, EMAIL, SUBJECT, TEXT)).thenReturn("email-123");
        when(resultService.recordSent(eq(NOTICE_ID), any(OffsetDateTime.class)))
                .thenReturn(recordedAt);

        var response = service.dispatch(GUARDIAN_ID, EMAIL, CHECKED_AT, SUBJECT, TEXT);

        verify(emailClient).send(KEY, EMAIL, SUBJECT, TEXT);
        assertThat(response.sendStatus()).isEqualTo("SENT");
        assertThat(response.sentAt()).isEqualTo(recordedAt);
        assertThat(response.resendAvailableAt()).isEqualTo(recordedAt.plusMinutes(1));
        assertThat(response.onboardingStep()).isEqualTo("CHILD");
    }

    @Test
    void 최초_발송이_거절되면_거절을_기록하고_오류를_전달한다() {
        var rejection = new GuardianEmailSendException(Outcome.REJECTED);
        when(emailClient.send(KEY, EMAIL, SUBJECT, TEXT)).thenThrow(rejection);

        assertThatThrownBy(() -> service.dispatch(GUARDIAN_ID, EMAIL, CHECKED_AT, SUBJECT, TEXT))
                .isSameAs(rejection);

        verify(resultService).recordRejected(NOTICE_ID);
        verifyNoMoreInteractions(resultService);
    }

    @Test
    void 발송_결과가_미확정이면_이력을_대기로_유지하고_오류를_전달한다() {
        var unknown = new GuardianEmailSendException(Outcome.UNKNOWN);
        when(emailClient.send(KEY, EMAIL, SUBJECT, TEXT)).thenThrow(unknown);

        assertThatThrownBy(() -> service.dispatch(GUARDIAN_ID, EMAIL, CHECKED_AT, SUBJECT, TEXT))
                .isSameAs(unknown);

        verifyNoInteractions(resultService);
    }
}
