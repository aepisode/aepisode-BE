package org.sopt.aepisode.consent.repository;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.sopt.aepisode.consent.domain.GuardianNotice;
import org.sopt.aepisode.consent.domain.GuardianNoticeStatus;
import org.sopt.aepisode.global.config.JpaAuditingConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
@Import(JpaAuditingConfig.class)
@ActiveProfiles("test")
class GuardianNoticeRepositoryTest {

    private static final OffsetDateTime CHECKED_AT =
            OffsetDateTime.parse("2026-12-31T15:00:00+09:00");
    private static final String EMAIL = "parent@example.com";

    @Autowired
    private GuardianNoticeRepository repository;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManager entityManager;

    @Test
    void 재발송에_실패하면_해당_보호자의_최근_시도와_최근_성공을_구분한다() {
        Long guardianId = insertGuardian();
        Long otherGuardianId = insertGuardian();
        OffsetDateTime sentAt = CHECKED_AT.plusSeconds(2);
        OffsetDateTime retryCheckedAt = CHECKED_AT.plusMinutes(5);

        GuardianNotice sent = repository.save(
                GuardianNotice.sent(guardianId, EMAIL, CHECKED_AT, sentAt));
        GuardianNotice failed = repository.save(
                GuardianNotice.failed(guardianId, EMAIL, retryCheckedAt));

        // 다른 보호자의 성공 기록이 가장 최근이어도 두 조회 결과에 섞이면 안 된다.
        repository.save(GuardianNotice.sent(otherGuardianId, "other@example.com",
                CHECKED_AT.plusMinutes(10), CHECKED_AT.plusMinutes(10).plusSeconds(1)));
        flushAndClear();

        GuardianNotice latestAttempt = repository.findFirstByGuardianIdOrderByIdDesc(guardianId)
                .orElseThrow();
        assertThat(latestAttempt.getId()).isEqualTo(failed.getId());
        assertThat(latestAttempt.getStatus()).isEqualTo(GuardianNoticeStatus.FAILED);
        assertThat(latestAttempt.getLegalGuardianCheckedAt().toInstant())
                .isEqualTo(retryCheckedAt.toInstant());
        assertThat(latestAttempt.getSentAt()).isNull();

        GuardianNotice latestSent = repository.findFirstByGuardianIdAndStatusOrderBySentAtDescIdDesc(
                guardianId, GuardianNoticeStatus.SENT).orElseThrow();
        assertThat(latestSent.getId()).isEqualTo(sent.getId());
        assertThat(latestSent.getStatus()).isEqualTo(GuardianNoticeStatus.SENT);
        assertThat(latestSent.getRecipientEmail()).isEqualTo(EMAIL);
        assertThat(latestSent.getChannel()).isEqualTo("EMAIL");
        assertThat(latestSent.getSentAt().toInstant()).isEqualTo(sentAt.toInstant());
        assertThat(latestSent.getRepliedAt()).isNull();
    }

    @Test
    void 성공_기록이_여러_개면_발송_시각이_최신이고_동률이면_ID가_큰_기록을_조회한다() {
        Long guardianId = insertGuardian();
        OffsetDateTime latestSentAt = CHECKED_AT.plusMinutes(10);

        repository.save(GuardianNotice.sent(guardianId, EMAIL, CHECKED_AT, latestSentAt));
        GuardianNotice expected = repository.save(
                GuardianNotice.sent(guardianId, EMAIL, CHECKED_AT, latestSentAt));

        // 발송은 더 일찍 성공했지만 DB에는 마지막에 기록된 경우를 만든다.
        repository.save(GuardianNotice.sent(guardianId, EMAIL, CHECKED_AT, CHECKED_AT.plusMinutes(1)));
        flushAndClear();

        assertThat(repository.findFirstByGuardianIdAndStatusOrderBySentAtDescIdDesc(
                guardianId, GuardianNoticeStatus.SENT))
                .map(GuardianNotice::getId)
                .contains(expected.getId());
    }

    @Test
    void 발송_이력이_없으면_최근_시도와_최근_성공이_모두_비어_있다() {
        Long guardianId = insertGuardian();

        assertThat(repository.findFirstByGuardianIdOrderByIdDesc(guardianId)).isEmpty();
        assertThat(repository.findFirstByGuardianIdAndStatusOrderBySentAtDescIdDesc(
                guardianId, GuardianNoticeStatus.SENT)).isEmpty();
    }

    private Long insertGuardian() {
        return jdbc.queryForObject("""
				INSERT INTO guardian (provider, subject, status, created_at, updated_at)
				VALUES ('GOOGLE', ?, 'ACTIVE', now(), now())
				RETURNING id
				""", Long.class, UUID.randomUUID().toString());
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }
}
