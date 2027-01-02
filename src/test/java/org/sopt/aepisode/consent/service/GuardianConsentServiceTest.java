package org.sopt.aepisode.consent.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.sopt.aepisode.auth.service.AuthenticatedUserService;
import org.sopt.aepisode.consent.domain.GuardianNotice;
import org.sopt.aepisode.consent.domain.GuardianNoticeStatus;
import org.sopt.aepisode.consent.dto.response.GetGuardianConsentResponse;
import org.sopt.aepisode.consent.dto.response.GetGuardianConsentResponse.SendStatus;
import org.sopt.aepisode.consent.repository.GuardianNoticeRepository;
import org.sopt.aepisode.guardian.service.GuardianService;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class GuardianConsentServiceTest {

    private static final Long GUARDIAN_ID = 1L;
    private static final String EMAIL = "parent@example.com";
    private static final String NEW_EMAIL = "new@example.com";
    private static final OffsetDateTime CHECKED_AT = OffsetDateTime.parse("2026-12-31T06:00:00Z");
    // DB에서 읽은 시각처럼 UTC와 소수점 이하 초를 넣는다.
    private static final OffsetDateTime SENT_AT = OffsetDateTime.parse("2026-12-31T06:00:02.123456Z");
    private static final OffsetDateTime REPLIED_AT = OffsetDateTime.parse("2026-12-30T16:30:00.987654Z");
    private static final OffsetDateTime SENT_AT_RESPONSE = OffsetDateTime.parse("2026-12-31T15:00:02+09:00");
    private static final OffsetDateTime REPLIED_AT_RESPONSE = OffsetDateTime.parse("2026-12-31T01:30:00+09:00");

    @Mock
    private AuthenticatedUserService authenticatedUserService;

    @Mock
    private GuardianService guardianService;

    @Mock
    private GuardianNoticeRepository noticeRepository;

    @InjectMocks
    private GuardianConsentService guardianConsentService;

    @BeforeEach
    void setUp() {
        when(authenticatedUserService.getCurrentUserId()).thenReturn(GUARDIAN_ID);
    }

    @Test
    void 메일을_보낸_적이_없으면_계정_이메일을_반환한다() {
        when(noticeRepository.findFirstByGuardianIdOrderByIdDesc(GUARDIAN_ID)).thenReturn(Optional.empty());
        when(guardianService.findLoginEmail(GUARDIAN_ID)).thenReturn(Optional.of(EMAIL));

        assertThat(guardianConsentService.getGuardianConsent())
                .isEqualTo(new GetGuardianConsentResponse(SendStatus.NONE, EMAIL, null, false, null));
    }

    @Test
    void 메일을_보낸_적도_계정_이메일도_없으면_이메일을_null로_반환한다() {
        when(noticeRepository.findFirstByGuardianIdOrderByIdDesc(GUARDIAN_ID)).thenReturn(Optional.empty());
        when(guardianService.findLoginEmail(GUARDIAN_ID)).thenReturn(Optional.empty());

        assertThat(guardianConsentService.getGuardianConsent())
                .isEqualTo(new GetGuardianConsentResponse(SendStatus.NONE, null, null, false, null));
    }

    @Test
    void 발송에_성공했으면_받는_이메일과_한국_시간을_초까지_반환한다() {
        GuardianNotice sent = GuardianNotice.sent(GUARDIAN_ID, EMAIL, CHECKED_AT, SENT_AT);
        givenNotices(sent, sent, null);

        assertThat(guardianConsentService.getGuardianConsent())
                .isEqualTo(new GetGuardianConsentResponse(SendStatus.SENT, EMAIL, SENT_AT_RESPONSE, false, null));
        verifyNoInteractions(guardianService);
    }

    @Test
    void 첫_발송에_실패했으면_발송_시각_없이_실패를_반환한다() {
        givenNotices(GuardianNotice.failed(GUARDIAN_ID, EMAIL, CHECKED_AT), null, null);

        assertThat(guardianConsentService.getGuardianConsent())
                .isEqualTo(new GetGuardianConsentResponse(SendStatus.FAILED, EMAIL, null, false, null));
    }

    @Test
    void 발송_결과를_확인하지_못했으면_실패로_반환한다() {
        givenNotices(GuardianNotice.pending(GUARDIAN_ID, EMAIL, CHECKED_AT), null, null);

        assertThat(guardianConsentService.getGuardianConsent().sendStatus()).isEqualTo(SendStatus.FAILED);
    }

    @Test
    void 결과를_확인하지_못하고_닫은_발송도_실패로_반환한다() {
        GuardianNotice closed = GuardianNotice.pending(GUARDIAN_ID, EMAIL, CHECKED_AT);
        closed.markUnconfirmed();
        givenNotices(closed, null, null);

        assertThat(guardianConsentService.getGuardianConsent())
                .isEqualTo(new GetGuardianConsentResponse(SendStatus.FAILED, EMAIL, null, false, null));
    }

    @Test
    void 이메일을_바꿔_다시_보내다_실패하면_새_이메일과_이전_성공_시각을_반환한다() {
        givenNotices(
                GuardianNotice.failed(GUARDIAN_ID, NEW_EMAIL, CHECKED_AT),
                GuardianNotice.sent(GUARDIAN_ID, EMAIL, CHECKED_AT, SENT_AT),
                null);

        assertThat(guardianConsentService.getGuardianConsent())
                .isEqualTo(new GetGuardianConsentResponse(
                        SendStatus.FAILED, NEW_EMAIL, SENT_AT_RESPONSE, false, null));
    }

    @Test
    void 회신을_받은_뒤_다시_보내도_회신_상태를_유지한다() {
        GuardianNotice resent = GuardianNotice.sent(GUARDIAN_ID, EMAIL, CHECKED_AT, SENT_AT);
        GuardianNotice replied = GuardianNotice.sent(GUARDIAN_ID, EMAIL, CHECKED_AT.minusDays(1), SENT_AT.minusDays(1));
        ReflectionTestUtils.setField(replied, "repliedAt", REPLIED_AT);
        givenNotices(resent, resent, replied);

        assertThat(guardianConsentService.getGuardianConsent())
                .isEqualTo(new GetGuardianConsentResponse(
                        SendStatus.SENT, EMAIL, SENT_AT_RESPONSE, true, REPLIED_AT_RESPONSE));
    }

    private void givenNotices(GuardianNotice latestAttempt, GuardianNotice latestSent, GuardianNotice latestReplied) {
        when(noticeRepository.findFirstByGuardianIdOrderByIdDesc(GUARDIAN_ID)).thenReturn(Optional.of(latestAttempt));
        when(noticeRepository.findFirstByGuardianIdAndStatusOrderBySentAtDescIdDesc(
                GUARDIAN_ID, GuardianNoticeStatus.SENT)).thenReturn(Optional.ofNullable(latestSent));
        when(noticeRepository.findFirstByGuardianIdAndRepliedAtIsNotNullOrderByRepliedAtDescIdDesc(GUARDIAN_ID))
                .thenReturn(Optional.ofNullable(latestReplied));
    }
}
