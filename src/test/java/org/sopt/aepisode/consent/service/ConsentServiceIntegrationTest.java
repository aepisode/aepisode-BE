package org.sopt.aepisode.consent.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sopt.aepisode.consent.domain.ConsentDecision;
import org.sopt.aepisode.consent.domain.ConsentEvent;
import org.sopt.aepisode.consent.domain.ConsentPurpose;
import org.sopt.aepisode.consent.domain.GuardianNotice;
import org.sopt.aepisode.consent.domain.Terms;
import org.sopt.aepisode.consent.repository.ConsentEventRepository;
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

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
@Import({JpaAuditingConfig.class, GuardianService.class, TermsConsentService.class, ConsentService.class})
@ActiveProfiles("test")
class ConsentServiceIntegrationTest {

    private static final String EMAIL = "parent@example.com";
    private static final OffsetDateTime SENT_AT = OffsetDateTime.parse("2027-01-02T10:00:00+09:00");

    @Autowired
    private ConsentService consentService;

    @Autowired
    private ConsentEventRepository consentEventRepository;

    @Autowired
    private GuardianNoticeRepository guardianNoticeRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Long guardianId;

    @BeforeEach
    void setUp() {
        guardianId = saveGuardian();
    }

    @Test
    void 필수_약관에_동의하고_메일_발송에_성공했으면_회신이_없어도_보호자_동의를_마친_것으로_본다() {
        agreeRequiredTerms();
        saveSentNotice(guardianId);

        assertThat(consentService.hasCompletedGuardianConsent(guardianId)).isTrue();
    }

    @Test
    void 메일_발송에_성공했어도_필수_약관_하나에_동의하지_않았으면_마치지_않은_것으로_본다() {
        agreeRequiredTerms();
        saveConsent(ConsentPurpose.CHILD_PRIVACY, ConsentDecision.DECLINED);
        saveSentNotice(guardianId);

        assertThat(consentService.hasCompletedGuardianConsent(guardianId)).isFalse();
    }

    @Test
    void 메일을_보낸_적이_없으면_마치지_않은_것으로_본다() {
        agreeRequiredTerms();

        assertThat(consentService.hasCompletedGuardianConsent(guardianId)).isFalse();
    }

    @Test
    void 메일_발송에_실패했거나_결과를_모르면_마치지_않은_것으로_본다() {
        agreeRequiredTerms();
        guardianNoticeRepository.save(GuardianNotice.failed(guardianId, EMAIL, SENT_AT));
        guardianNoticeRepository.save(GuardianNotice.pending(guardianId, EMAIL, SENT_AT));

        assertThat(consentService.hasCompletedGuardianConsent(guardianId)).isFalse();
    }

    @Test
    void 발송에_성공한_뒤_다시_보내기에_실패해도_마친_것으로_본다() {
        agreeRequiredTerms();
        saveSentNotice(guardianId);
        guardianNoticeRepository.save(GuardianNotice.failed(guardianId, EMAIL, SENT_AT.plusMinutes(1)));

        assertThat(consentService.hasCompletedGuardianConsent(guardianId)).isTrue();
    }

    @Test
    void 다른_보호자의_발송_이력으로는_마친_것으로_보지_않는다() {
        agreeRequiredTerms();
        saveSentNotice(saveGuardian());

        assertThat(consentService.hasCompletedGuardianConsent(guardianId)).isFalse();
    }

    private void agreeRequiredTerms() {
        Terms.requiredTerms().forEach(terms -> saveConsent(terms.getPurpose(), ConsentDecision.AGREED));
    }

    private void saveConsent(ConsentPurpose purpose, ConsentDecision decision) {
        consentEventRepository.save(new ConsentEvent(guardianId, purpose, "1.0", decision));
    }

    private void saveSentNotice(Long noticeGuardianId) {
        guardianNoticeRepository.save(GuardianNotice.sent(noticeGuardianId, EMAIL, SENT_AT, SENT_AT));
    }

    private Long saveGuardian() {
        return jdbcTemplate.queryForObject("""
				INSERT INTO guardian (provider, subject, status, created_at, updated_at)
				VALUES ('google', ?, 'ACTIVE', now(), now()) RETURNING id
				""", Long.class, UUID.randomUUID().toString());
    }
}
