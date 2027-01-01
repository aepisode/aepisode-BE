package org.sopt.aepisode.consent.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.sopt.aepisode.auth.service.AuthenticatedUserService;
import org.sopt.aepisode.consent.domain.GuardianNotice;
import org.sopt.aepisode.consent.dto.response.GetGuardianConsentResponse;
import org.sopt.aepisode.consent.dto.response.GetGuardianConsentResponse.SendStatus;
import org.sopt.aepisode.consent.repository.GuardianNoticeRepository;
import org.sopt.aepisode.global.config.JpaAuditingConfig;
import org.sopt.aepisode.guardian.service.GuardianService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
@Import({
        JpaAuditingConfig.class,
        GuardianService.class,
        GuardianNoticeResultService.class,
        GuardianConsentService.class
})
@ActiveProfiles("test")
class GuardianConsentServiceIntegrationTest {

    private static final String EMAIL = "parent@example.com";
    private static final OffsetDateTime SENT_AT = OffsetDateTime.parse("2026-12-31T15:00:00+09:00");

    @Autowired
    private GuardianConsentService guardianConsentService;

    @Autowired
    private GuardianNoticeResultService resultService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoSpyBean
    private GuardianNoticeRepository noticeRepository;

    @MockitoBean
    private AuthenticatedUserService authenticatedUserService;

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 조회하는_도중에_발송_성공이_기록돼도_조회에_실패하지_않는다() {
        Long guardianId = insertGuardian();
        try {
            Long noticeId = noticeRepository.save(GuardianNotice.pending(guardianId, EMAIL, SENT_AT)).getId();
            when(authenticatedUserService.getCurrentUserId()).thenReturn(guardianId);

            // 마지막 시도를 읽은 직후 다른 트랜잭션이 같은 이력을 발송 성공으로 바꾼다.
            doAnswer(invocation -> {
                GuardianNotice latestAttempt = entityManager.find(GuardianNotice.class, noticeId);
                var otherTransaction = new TransactionTemplate(transactionManager);
                otherTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                otherTransaction.executeWithoutResult(status -> resultService.recordSent(noticeId, SENT_AT));
                return Optional.of(latestAttempt);
            }).when(noticeRepository).findFirstByGuardianIdOrderByIdDesc(guardianId);

            assertThat(guardianConsentService.getGuardianConsent())
                    .isEqualTo(new GetGuardianConsentResponse(SendStatus.FAILED, EMAIL, null, false, null));
        } finally {
            // 이 테스트는 실제 커밋을 사용하므로 이 테스트가 만든 행만 정리한다.
            jdbc.update("DELETE FROM guardian_notice WHERE guardian_id = ?", guardianId);
            jdbc.update("DELETE FROM guardian WHERE id = ?", guardianId);
        }
    }

    private Long insertGuardian() {
        return jdbc.queryForObject("""
                INSERT INTO guardian (provider, subject, status, created_at, updated_at)
                VALUES ('GOOGLE', ?, 'ACTIVE', now(), now())
                RETURNING id
                """, Long.class, UUID.randomUUID().toString());
    }
}
