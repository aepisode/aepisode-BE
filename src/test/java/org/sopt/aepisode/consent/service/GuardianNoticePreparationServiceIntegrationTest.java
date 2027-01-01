package org.sopt.aepisode.consent.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.sopt.aepisode.consent.exception.ConsentErrorCode;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
@Import({
        JpaAuditingConfig.class,
        GuardianService.class,
        GuardianConsentEmailResendGuard.class,
        GuardianNoticePreparationService.class,
        GuardianNoticeResultService.class
})
@ActiveProfiles("test")
class GuardianNoticePreparationServiceIntegrationTest {

    private static final String EMAIL = "parent@example.com";
    private static final OffsetDateTime CHECKED_AT =
            OffsetDateTime.parse("2026-12-31T15:00:00+09:00");

    @Autowired
    private GuardianNoticePreparationService preparationService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private GuardianNoticeResultService resultService;

    @Autowired
    private EntityManager entityManager;

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 같은_보호자가_동시에_발송을_준비하면_한_건만_생성하고_두_번째_요청을_거절한다() throws Exception {
        Long guardianId = insertGuardian();
        var transactions = new TransactionTemplate(transactionManager);
        var firstPrepared = new CompletableFuture<Long>();
        var releaseFirst = new CompletableFuture<Void>();
        var secondSession = new CompletableFuture<Integer>();
        var firstSession = new AtomicInteger();

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<?> first = executor.submit(() -> transactions.executeWithoutResult(status -> {
                firstSession.set(currentSessionId());
                Long noticeId = preparationService.prepare(guardianId, EMAIL, CHECKED_AT);
                firstPrepared.complete(noticeId);

                // prepare()가 참여한 트랜잭션을 열어 둬서 보호자 행의 잠금을 유지한다.
                releaseFirst.orTimeout(15, TimeUnit.SECONDS).join();
            }));

            try {
                Long firstNoticeId = firstPrepared.get(10, TimeUnit.SECONDS);

                Future<Long> second = executor.submit(() -> transactions.execute(status -> {
                    jdbc.execute("SET LOCAL lock_timeout = '10s'");
                    secondSession.complete(currentSessionId());
                    return preparationService.prepare(guardianId, EMAIL, CHECKED_AT);
                }));

                int secondSessionId = secondSession.get(5, TimeUnit.SECONDS);
                awaitBlockedBy(secondSessionId, firstSession.get());

                releaseFirst.complete(null);
                first.get(5, TimeUnit.SECONDS);

                assertThatThrownBy(() -> second.get(5, TimeUnit.SECONDS))
                        .isInstanceOfSatisfying(ExecutionException.class, exception ->
                                assertThat(exception.getCause())
                                        .isInstanceOfSatisfying(BusinessException.class, businessException ->
                                                assertThat(businessException.getErrorCode())
                                                        .isEqualTo(ConsentErrorCode.EMAIL_RESEND_TOO_SOON)));

                assertThat(jdbc.queryForList("""
                        SELECT id FROM guardian_notice
                        WHERE guardian_id = ? AND status = 'PENDING'
                        """, Long.class, guardianId))
                        .containsExactly(firstNoticeId);
            } finally {
                // 단언이 실패해도 첫 번째 작업이 잠금을 잡은 채 기다리지 않게 한다.
                releaseFirst.complete(null);
            }
        } finally {
            // 이 테스트는 실제 커밋을 사용하므로 이 테스트가 만든 행만 정리한다.
            jdbc.update("DELETE FROM guardian_notice WHERE guardian_id = ?", guardianId);
            jdbc.update("DELETE FROM guardian WHERE id = ?", guardianId);
        }
    }

    @Test
    void 다른_보호자에게_발송_대기가_있어도_내_첫_발송을_준비할_수_있다() {
        Long firstGuardianId = insertGuardian();
        Long secondGuardianId = insertGuardian();

        Long firstNoticeId = preparationService.prepare(firstGuardianId, EMAIL, CHECKED_AT);
        Long secondNoticeId = preparationService.prepare(
                secondGuardianId, "other@example.com", CHECKED_AT);

        assertThat(secondNoticeId).isNotEqualTo(firstNoticeId);
        assertThat(jdbc.queryForObject("""
                SELECT guardian_id FROM guardian_notice
                WHERE id = ? AND status = 'PENDING'
                """, Long.class, secondNoticeId))
                .isEqualTo(secondGuardianId);
    }

    @Test
    void 같은_발송의_성공을_두_번_기록해도_최초_발송_시각을_유지한다() {
        Long noticeId = preparationService.prepare(insertGuardian(), EMAIL, CHECKED_AT);
        OffsetDateTime firstSentAt = CHECKED_AT.plusSeconds(2);

        resultService.recordSent(noticeId, firstSentAt);
        OffsetDateTime recordedAt = resultService.recordSent(noticeId, firstSentAt.plusSeconds(30));

        assertThat(recordedAt.toInstant()).isEqualTo(firstSentAt.toInstant());

        // 다른 결과까지 들어오면 이미 확정된 성공을 덮어쓰지 않는다.
        assertThatThrownBy(() -> resultService.recordRejected(noticeId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("발송 대기 중인 이력만 결과를 기록할 수 있습니다.");
    }

    @Test
    void 같은_발송의_거절을_두_번_기록해도_실패_상태와_빈_발송_시각을_유지한다() {
        Long noticeId = preparationService.prepare(insertGuardian(), EMAIL, CHECKED_AT);

        resultService.recordRejected(noticeId);
        resultService.recordRejected(noticeId);

        entityManager.flush();
        assertThat(jdbc.queryForObject("""
            SELECT count(*) FROM guardian_notice
            WHERE id = ? AND status = 'FAILED' AND sent_at IS NULL
            """, Long.class, noticeId))
                .isEqualTo(1L);
    }

    private int currentSessionId() {
        return jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class);
    }

    private void awaitBlockedBy(int waitingSessionId, int blockingSessionId)
            throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);

        while (System.nanoTime() < deadline) {
            Boolean blocked = jdbc.queryForObject(
                    "SELECT ? = ANY(pg_blocking_pids(?))",
                    Boolean.class, blockingSessionId, waitingSessionId);
            if (Boolean.TRUE.equals(blocked)) {
                return;
            }
            Thread.sleep(25);
        }

        throw new AssertionError("두 번째 요청이 첫 번째 요청의 DB 잠금을 기다리지 않았습니다.");
    }

    private Long insertGuardian() {
        return jdbc.queryForObject("""
                INSERT INTO guardian (provider, subject, status, created_at, updated_at)
                VALUES ('GOOGLE', ?, 'ACTIVE', now(), now())
                RETURNING id
                """, Long.class, UUID.randomUUID().toString());
    }
}
