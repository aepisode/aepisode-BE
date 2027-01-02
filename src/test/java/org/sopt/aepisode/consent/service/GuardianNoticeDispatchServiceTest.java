package org.sopt.aepisode.consent.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.sopt.aepisode.auth.service.AuthenticatedUserService;
import org.sopt.aepisode.consent.dto.request.SendGuardianConsentEmailRequest;
import org.sopt.aepisode.consent.exception.ConsentErrorCode;
import org.sopt.aepisode.consent.exception.GuardianEmailSendException;
import org.sopt.aepisode.consent.exception.GuardianEmailSendException.Outcome;
import org.sopt.aepisode.consent.infrastructure.resend.ResendEmailClient;
import org.sopt.aepisode.global.exception.BusinessException;

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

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

    @Mock
    private RequiredTermsConsentReader requiredTermsConsentReader;

    @Mock
    private AuthenticatedUserService authenticatedUserService;

    @Mock
    private GuardianConsentEmailValidator requestValidator;

    private GuardianNoticeDispatchService service;

    @BeforeEach
    void setUp() {
        service = new GuardianNoticeDispatchService(
                requiredTermsConsentReader,
                preparationService,
                emailClient,
                resultService,
                authenticatedUserService,
                requestValidator,
                "test",
                SUBJECT,
                TEXT
        );
    }

    @Test
    void 발송이_접수되면_저장된_성공_시각을_기준으로_재발송_가능_시각을_반환한다() {
        givenReadyToSend();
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
        givenReadyToSend();
        var rejection = new GuardianEmailSendException(Outcome.REJECTED);
        when(emailClient.send(KEY, EMAIL, SUBJECT, TEXT)).thenThrow(rejection);

        assertThatThrownBy(() -> service.dispatch(GUARDIAN_ID, EMAIL, CHECKED_AT, SUBJECT, TEXT))
                .isSameAs(rejection);

        verify(resultService).recordRejected(NOTICE_ID);
        verifyNoMoreInteractions(resultService);
    }

    @Test
    void 발송_결과가_미확정이면_이력을_대기로_유지하고_오류를_전달한다() {
        givenReadyToSend();
        var unknown = new GuardianEmailSendException(Outcome.UNKNOWN);
        when(emailClient.send(KEY, EMAIL, SUBJECT, TEXT)).thenThrow(unknown);

        assertThatThrownBy(() -> service.dispatch(GUARDIAN_ID, EMAIL, CHECKED_AT, SUBJECT, TEXT))
                .isSameAs(unknown);

        verifyNoInteractions(resultService);
    }

    @Test
    void 복구에_성공하면_기존_멱등키로_요청하고_성공을_기록한다() {
        givenRecovery();
        OffsetDateTime recordedAt = CHECKED_AT.plusSeconds(3);
        when(emailClient.send(KEY, EMAIL, SUBJECT, TEXT)).thenReturn("email-123");
        when(resultService.recordSent(eq(NOTICE_ID), any(OffsetDateTime.class))).thenReturn(recordedAt);

        var response = service.dispatch(GUARDIAN_ID, EMAIL, CHECKED_AT, SUBJECT, TEXT);

        assertThat(response.sendStatus()).isEqualTo("SENT");
        assertThat(response.sentAt()).isEqualTo(recordedAt);
    }

    @ParameterizedTest
    @EnumSource(value = Outcome.class, names = {"REJECTED", "UNKNOWN"})
    void 복구가_거절되거나_결과를_모르면_이력을_대기로_유지한다(Outcome outcome) {
        givenRecovery();
        var failure = new GuardianEmailSendException(outcome);
        when(emailClient.send(KEY, EMAIL, SUBJECT, TEXT)).thenThrow(failure);

        assertThatThrownBy(() -> service.dispatch(GUARDIAN_ID, EMAIL, CHECKED_AT, SUBJECT, TEXT))
                .isSameAs(failure);

        verifyNoInteractions(resultService);
    }

    @Test
    void 메일_문구가_바뀌어_복구할_수_없으면_이력을_닫고_오류를_전달한다() {
        givenRecovery();
        var mismatch = new GuardianEmailSendException(Outcome.CONTENT_MISMATCH);
        when(emailClient.send(KEY, EMAIL, SUBJECT, TEXT)).thenThrow(mismatch);

        assertThatThrownBy(() -> service.dispatch(GUARDIAN_ID, EMAIL, CHECKED_AT, SUBJECT, TEXT))
                .isSameAs(mismatch);

        verify(resultService).recordUnconfirmed(NOTICE_ID);
        verifyNoMoreInteractions(resultService);
    }

    @Test
    void 필수_약관_동의를_마치지_않으면_발송_이력을_만들거나_메일을_보내지_않는다() {
        when(requiredTermsConsentReader.hasCompletedRequiredTerms(GUARDIAN_ID)).thenReturn(false);

        assertThatThrownBy(() -> service.dispatch(GUARDIAN_ID, EMAIL, CHECKED_AT, SUBJECT, TEXT))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.getErrorCode())
                                .isEqualTo(ConsentErrorCode.REQUIRED_TERMS_NOT_COMPLETED));

        verifyNoInteractions(preparationService, emailClient, resultService);
    }

    @Test
    void 요청값_검증에_실패하면_약관_조회와_발송_준비를_진행하지_않는다() {
        var request = new SendGuardianConsentEmailRequest("invalid", true);
        var invalidEmail = new BusinessException(ConsentErrorCode.INVALID_EMAIL);

        when(authenticatedUserService.getCurrentUserId()).thenReturn(GUARDIAN_ID);
        doThrow(invalidEmail).when(requestValidator).validate(request);

        assertThatThrownBy(() -> service.send(request)).isSameAs(invalidEmail);

        verifyNoInteractions(requiredTermsConsentReader, preparationService, emailClient, resultService);
    }

    private void givenReadyToSend() {
        givenPrepared(false);
    }

    private void givenRecovery() {
        givenPrepared(true);
    }

    private void givenPrepared(boolean recovery) {
        when(requiredTermsConsentReader.hasCompletedRequiredTerms(GUARDIAN_ID)).thenReturn(true);
        when(preparationService.prepare(GUARDIAN_ID, EMAIL, CHECKED_AT))
                .thenReturn(new PreparedGuardianNotice(NOTICE_ID, recovery));
    }
}
