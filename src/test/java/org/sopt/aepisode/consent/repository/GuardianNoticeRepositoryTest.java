package org.sopt.aepisode.consent.repository;

import jakarta.persistence.EntityManager;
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

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

    @Test
    void 대기_이력의_발송이_성공하면_같은_행에_성공_상태와_발송_시각을_저장한다() {
        Long guardianId = insertGuardian();
        GuardianNotice pending = repository.save(
                GuardianNotice.pending(guardianId, EMAIL, CHECKED_AT));
        Long noticeId = pending.getId();
        flushAndClear();

        GuardianNotice stored = repository.findById(noticeId).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(GuardianNoticeStatus.PENDING);
        assertThat(stored.getSentAt()).isNull();

        OffsetDateTime sentAt = CHECKED_AT.plusSeconds(2);
        stored.markSent(sentAt);
        flushAndClear();

        GuardianNotice result = repository.findById(noticeId).orElseThrow();
        assertThat(result.getStatus()).isEqualTo(GuardianNoticeStatus.SENT);
        assertThat(result.getSentAt().toInstant()).isEqualTo(sentAt.toInstant());
    }

    @Test
    void 대기_이력의_발송이_거절되면_같은_행에_실패_상태만_저장한다() {
        Long guardianId = insertGuardian();
        GuardianNotice pending = repository.save(
                GuardianNotice.pending(guardianId, EMAIL, CHECKED_AT));
        Long noticeId = pending.getId();
        flushAndClear();

        GuardianNotice stored = repository.findById(noticeId).orElseThrow();
        stored.markFailed();
        flushAndClear();

        GuardianNotice result = repository.findById(noticeId).orElseThrow();
        assertThat(result.getStatus()).isEqualTo(GuardianNoticeStatus.FAILED);
        assertThat(result.getSentAt()).isNull();
    }

    @Test
    void 이미_성공한_발송_이력은_실패로_덮어쓸_수_없다() {
        GuardianNotice notice = GuardianNotice.pending(1L, EMAIL, CHECKED_AT);
        OffsetDateTime sentAt = CHECKED_AT.plusSeconds(2);
        notice.markSent(sentAt);

        assertThatThrownBy(notice::markFailed)
                .isInstanceOf(IllegalStateException.class);

        assertThat(notice.getStatus()).isEqualTo(GuardianNoticeStatus.SENT);
        assertThat(notice.getSentAt()).isEqualTo(sentAt);
    }

    @Test
    void 회신이_여러_개면_가장_최근에_회신한_이력을_조회한다() {
        Long guardianId = insertGuardian();
        Long expectedId = insertRepliedNotice(guardianId, CHECKED_AT.plusHours(2));

        // 나중에 보낸 메일에 먼저 회신하고, 그 뒤에 다시 보낸 경우를 만든다.
        insertRepliedNotice(guardianId, CHECKED_AT.plusHours(1));
        repository.save(GuardianNotice.sent(guardianId, EMAIL, CHECKED_AT, CHECKED_AT.plusHours(3)));
        flushAndClear();

        GuardianNotice replied = repository
                .findFirstByGuardianIdAndRepliedAtIsNotNullOrderByRepliedAtDescIdDesc(guardianId)
                .orElseThrow();
        assertThat(replied.getId()).isEqualTo(expectedId);
        assertThat(replied.getRepliedAt().toInstant()).isEqualTo(CHECKED_AT.plusHours(2).toInstant());
    }

    @Test
    void 내_메일에_회신이_없으면_다른_보호자의_회신이_있어도_조회되지_않는다() {
        Long guardianId = insertGuardian();
        repository.save(GuardianNotice.sent(guardianId, EMAIL, CHECKED_AT, CHECKED_AT.plusSeconds(2)));
        insertRepliedNotice(insertGuardian(), CHECKED_AT.plusHours(1));
        flushAndClear();

        assertThat(repository.findFirstByGuardianIdAndRepliedAtIsNotNullOrderByRepliedAtDescIdDesc(guardianId))
                .isEmpty();
    }

    // 회신 시각을 기록하는 기능이 아직 없어 DB에 직접 넣는다.
    private Long insertRepliedNotice(Long guardianId, OffsetDateTime repliedAt) {
        Long noticeId = repository.saveAndFlush(
                GuardianNotice.sent(guardianId, EMAIL, CHECKED_AT, CHECKED_AT.plusSeconds(2))).getId();
        jdbc.update("UPDATE guardian_notice SET replied_at = ? WHERE id = ?", repliedAt, noticeId);
        return noticeId;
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
