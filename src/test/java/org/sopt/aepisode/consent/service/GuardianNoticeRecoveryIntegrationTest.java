package org.sopt.aepisode.consent.service;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.sopt.aepisode.auth.service.AuthenticatedUserService;
import org.sopt.aepisode.consent.exception.ConsentErrorCode;
import org.sopt.aepisode.consent.exception.GuardianEmailSendException;
import org.sopt.aepisode.consent.exception.GuardianEmailSendException.Outcome;
import org.sopt.aepisode.consent.infrastructure.resend.ResendEmailClient;
import org.sopt.aepisode.global.config.JpaAuditingConfig;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.guardian.service.GuardianService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
@Import({
        JpaAuditingConfig.class,
        GuardianService.class,
        GuardianConsentEmailResendGuard.class,
        GuardianNoticePreparationService.class,
        GuardianNoticePreparationService.class,
        GuardianNoticeResultService.class
})
@ActiveProfiles("test")
class GuardianNoticeRecoveryIntegrationTest {

    private static final String EMAIL = "parent@example.com";
    private static final String NEW_EMAIL = "new@example.com";
    private static final OffsetDateTime CHECKED_AT = OffsetDateTime.parse("2027-01-01T15:00:00+09:00");

    @Autowired
    private GuardianNoticePreparationService preparationService;

    @Autowired
    private GuardianNoticeResultService resultService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManager entityManager;

    @Test
    void 결과를_모르는_발송을_같은_이메일로_다시_요청하면_기존_이력을_다시_쓴다() {
        Long guardianId = insertGuardian();
        Long noticeId = insertPending(guardianId, "2 minutes", "2 minutes");

        assertThat(prepare(guardianId, EMAIL)).isEqualTo(new PreparedGuardianNotice(noticeId, true));
        assertThat(statuses(guardianId)).containsExactly("PENDING");
    }

    @Test
    void 복구를_시도한_뒤_1분_안에_다시_요청하면_거절한다() {
        Long guardianId = insertGuardian();
        insertPending(guardianId, "2 minutes", "2 minutes");
        prepare(guardianId, EMAIL);

        assertTooSoon(guardianId, EMAIL);
    }

    @Test
    void 마지막_시도부터_1분이_지나지_않았으면_이메일을_바꿔도_거절한다() {
        Long guardianId = insertGuardian();
        insertPending(guardianId, "2 hours", "30 seconds");

        assertTooSoon(guardianId, NEW_EMAIL);
        assertThat(statuses(guardianId)).containsExactly("PENDING");
    }

    @Test
    void 이메일을_바꿔_요청하면_기존_이력을_닫고_새로_보낸다() {
        Long guardianId = insertGuardian();
        Long oldNoticeId = insertPending(guardianId, "2 minutes", "2 minutes");

        PreparedGuardianNotice prepared = prepare(guardianId, NEW_EMAIL);

        assertThat(prepared.noticeId()).isNotEqualTo(oldNoticeId);
        assertThat(prepared.recovery()).isFalse();
        assertThat(statuses(guardianId)).containsExactly("UNCONFIRMED", "PENDING");
    }

    @Test
    void 첫_시도부터_23시간이_지나면_같은_이메일이어도_새로_보낸다() {
        Long guardianId = insertGuardian();
        insertPending(guardianId, "23 hours", "2 minutes");

        assertThat(prepare(guardianId, EMAIL).recovery()).isFalse();
        assertThat(statuses(guardianId)).containsExactly("UNCONFIRMED", "PENDING");
    }

    @Test
    void 다른_보호자의_결과를_모르는_발송은_다시_쓰지_않는다() {
        Long other = insertGuardian();
        insertPending(other, "2 minutes", "2 minutes");

        assertThat(prepare(insertGuardian(), EMAIL).recovery()).isFalse();
        assertThat(statuses(other)).containsExactly("PENDING");
    }

    @Test
    void 응답을_받지_못한_발송을_다시_요청하면_같은_멱등키로_확인해_성공으로_저장한다() {
        Long guardianId = insertGuardian();
        Long noticeId = insertPending(guardianId, "2 minutes", "2 minutes");
        ResendEmailClient emailClient = mock(ResendEmailClient.class);
        when(emailClient.send("test/guardian-notice/" + noticeId, EMAIL, "제목", "본문")).thenReturn("email-123");

        dispatch(emailClient, guardianId);

        assertThat(statuses(guardianId)).containsExactly("SENT");
    }

    @Test
    void 메일_문구가_바뀌어_이력을_닫으면_다음_요청은_기다리지_않고_새로_보낸다() {
        Long guardianId = insertGuardian();
        Long noticeId = insertPending(guardianId, "2 minutes", "2 minutes");
        ResendEmailClient emailClient = mock(ResendEmailClient.class);
        when(emailClient.send("test/guardian-notice/" + noticeId, EMAIL, "제목", "본문"))
                .thenThrow(new GuardianEmailSendException(Outcome.CONTENT_MISMATCH));

        assertThatThrownBy(() -> dispatch(emailClient, guardianId)).isInstanceOf(GuardianEmailSendException.class);
        dispatch(emailClient, guardianId);

        assertThat(statuses(guardianId)).containsExactly("UNCONFIRMED", "SENT");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 동시에_복구를_요청하면_한_건만_진행한다() throws Exception {
        int requests = 4;
        Long guardianId = insertGuardian();
        try (ExecutorService executor = Executors.newFixedThreadPool(requests)) {
            Long noticeId = insertPending(guardianId, "2 minutes", "2 minutes");
            CyclicBarrier start = new CyclicBarrier(requests);
            Callable<PreparedGuardianNotice> request = () -> {
                start.await(10, TimeUnit.SECONDS);
                try {
                    return preparationService.prepare(guardianId, EMAIL, CHECKED_AT);
                } catch (BusinessException exception) {
                    assertThat(exception.getErrorCode()).isEqualTo(ConsentErrorCode.EMAIL_RESEND_TOO_SOON);
                    return null;
                }
            };
            List<Future<PreparedGuardianNotice>> futures = new ArrayList<>();
            for (int i = 0; i < requests; i++) {
                futures.add(executor.submit(request));
            }

            List<PreparedGuardianNotice> results = new ArrayList<>();
            for (Future<PreparedGuardianNotice> future : futures) {
                results.add(future.get(20, TimeUnit.SECONDS));
            }

            assertThat(results).filteredOn(result -> result != null)
                    .containsExactly(new PreparedGuardianNotice(noticeId, true));
            assertThat(statuses(guardianId)).containsExactly("PENDING");
        } finally {
            // 이 테스트는 실제 커밋을 사용하므로 이 테스트가 만든 행만 정리한다.
            jdbc.update("DELETE FROM guardian_notice WHERE guardian_id = ?", guardianId);
            jdbc.update("DELETE FROM guardian WHERE id = ?", guardianId);
        }
    }

    private void dispatch(ResendEmailClient emailClient, Long guardianId) {
        RequiredTermsConsentReader termsReader = mock(RequiredTermsConsentReader.class);
        when(termsReader.hasCompletedRequiredTerms(guardianId)).thenReturn(true);
        var dispatchService = new GuardianNoticeDispatchService(
                termsReader, preparationService, emailClient, resultService,
                mock(AuthenticatedUserService.class), mock(GuardianConsentEmailValidator.class),
                "test", "제목", "본문");
        try {
            dispatchService.dispatch(guardianId, EMAIL, CHECKED_AT, "제목", "본문");
        } finally {
            entityManager.flush();
            entityManager.clear();
        }
    }

    private PreparedGuardianNotice prepare(Long guardianId, String email) {
        PreparedGuardianNotice prepared = preparationService.prepare(guardianId, email, CHECKED_AT);
        // 다음 조회가 메모리에 남은 값 대신 DB에 저장된 값을 읽게 한다.
        entityManager.flush();
        entityManager.clear();
        return prepared;
    }

    private void assertTooSoon(Long guardianId, String email) {
        assertThatThrownBy(() -> prepare(guardianId, email))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(ConsentErrorCode.EMAIL_RESEND_TOO_SOON));
    }

    private List<String> statuses(Long guardianId) {
        return jdbc.queryForList(
                "SELECT status FROM guardian_notice WHERE guardian_id = ? ORDER BY id", String.class, guardianId);
    }

    private Long insertPending(Long guardianId, String firstAttemptedAgo, String lastAttemptedAgo) {
        return jdbc.queryForObject("""
                INSERT INTO guardian_notice (guardian_id, channel, recipient_email, status,
                    legal_guardian_checked_at, created_at, updated_at)
                VALUES (?, 'EMAIL', ?, 'PENDING', now(), now() - ?::interval, now() - ?::interval)
                RETURNING id
                """, Long.class, guardianId, EMAIL, firstAttemptedAgo, lastAttemptedAgo);
    }

    private Long insertGuardian() {
        return jdbc.queryForObject("""
                INSERT INTO guardian (provider, subject, status, created_at, updated_at)
                VALUES ('GOOGLE', ?, 'ACTIVE', now(), now())
                RETURNING id
                """, Long.class, UUID.randomUUID().toString());
    }
}
