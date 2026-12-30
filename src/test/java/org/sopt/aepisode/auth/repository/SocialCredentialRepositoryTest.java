package org.sopt.aepisode.auth.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.sopt.aepisode.auth.domain.SocialCredential;
import org.sopt.aepisode.auth.domain.SocialProvider;
import org.sopt.aepisode.global.config.JpaAuditingConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
@Import(JpaAuditingConfig.class)
@ActiveProfiles("test")
class SocialCredentialRepositoryTest {

	private static final ZoneId SERVICE_ZONE = ZoneId.of("Asia/Seoul");
	private static final String TEST_STATUS = "TEST_STATUS";
	private static final String ENCRYPTED_TOKEN_FIXTURE = "encrypted-test-value";

	@Autowired
	private SocialCredentialRepository repository;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private EntityManager entityManager;

	@Test
	void 소셜_인증_정보를_저장하면_ID와_생성_및_수정_시각이_기록된다() {
		Long guardianId = insertGuardian(SocialProvider.APPLE);
		Instant beforeSave = Instant.now().truncatedTo(ChronoUnit.MILLIS);

		SocialCredential credential = saveCredential(guardianId, SocialProvider.APPLE);
		Instant afterSave = Instant.now();
		entityManager.clear();

		SocialCredential savedCredential = repository.findById(credential.getId()).orElseThrow();
		assertThat(savedCredential.getId()).isNotNull();
		assertThat(savedCredential.getGuardianId()).isEqualTo(guardianId);
		assertThat(savedCredential.getProvider()).isEqualTo(SocialProvider.APPLE);
		assertThat(savedCredential.getEncryptedRefreshToken()).isEqualTo(ENCRYPTED_TOKEN_FIXTURE);
		assertThat(savedCredential.getStatus()).isEqualTo(TEST_STATUS);
		assertThat(savedCredential.getRetryCount()).isZero();
		assertThat(savedCredential.getNextRetryAt()).isNull();
		assertThat(savedCredential.getFailureCode()).isNull();
		assertThat(savedCredential.getRetentionExpiresAt()).isNull();
		assertThat(savedCredential.getCreatedAt().atZone(SERVICE_ZONE).toInstant())
				.isBetween(beforeSave, afterSave);
		assertThat(savedCredential.getUpdatedAt()).isEqualTo(savedCredential.getCreatedAt());
	}

	@Test
	void 보호자와_소셜_로그인_제공자가_일치하는_인증_정보만_조회된다() {
		Long guardianId = insertGuardian(SocialProvider.APPLE);
		Long otherGuardianId = insertGuardian(SocialProvider.APPLE);
		SocialCredential credential = saveCredential(guardianId, SocialProvider.APPLE);
		SocialCredential otherCredential = saveCredential(otherGuardianId, SocialProvider.APPLE);
		entityManager.clear();

		assertThat(repository.findByGuardianIdAndProvider(guardianId, SocialProvider.APPLE))
				.get()
				.extracting(SocialCredential::getId)
				.isEqualTo(credential.getId());
		assertThat(repository.findByGuardianIdAndProvider(guardianId, SocialProvider.GOOGLE)).isEmpty();
		assertThat(repository.findByGuardianIdAndProvider(otherGuardianId, SocialProvider.APPLE))
				.get()
				.extracting(SocialCredential::getId)
				.isEqualTo(otherCredential.getId());
		assertThat(repository.findAllByGuardianId(guardianId))
				.extracting(SocialCredential::getId)
				.containsExactly(credential.getId());
	}

	@Test
	void Google_보호자의_소셜_인증_정보를_저장하지_않으면_조회_결과가_비어_있다() {
		Long guardianId = insertGuardian(SocialProvider.GOOGLE);
		Long appleGuardianId = insertGuardian(SocialProvider.APPLE);
		saveCredential(appleGuardianId, SocialProvider.APPLE);
		entityManager.clear();

		assertThat(repository.findByGuardianIdAndProvider(guardianId, SocialProvider.GOOGLE)).isEmpty();
		assertThat(repository.findAllByGuardianId(guardianId)).isEmpty();
	}

	@Test
	void 동일한_보호자와_제공자의_소셜_인증_정보는_중복_저장할_수_없다() {
		Long guardianId = insertGuardian(SocialProvider.APPLE);
		saveCredential(guardianId, SocialProvider.APPLE);

		assertThatThrownBy(() -> saveCredential(guardianId, SocialProvider.APPLE))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("uk_social_credential_guardian_provider");
	}

	@Test
	void 존재하지_않는_보호자의_소셜_인증_정보는_저장할_수_없다() {
		assertThatThrownBy(() -> saveCredential(Long.MIN_VALUE, SocialProvider.APPLE))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("fk_social_credential_guardian");
	}

	@Test
	void 보호자를_삭제하면_소셜_인증_정보는_유지되고_보호자_ID만_NULL이_된다() {
		Long guardianId = insertGuardian(SocialProvider.APPLE);
		Long anotherDeletedGuardianId = insertGuardian(SocialProvider.APPLE);
		Long otherGuardianId = insertGuardian(SocialProvider.APPLE);
		SocialCredential credential = saveCredential(guardianId, SocialProvider.APPLE);
		SocialCredential anotherCredential = saveCredential(anotherDeletedGuardianId, SocialProvider.APPLE);
		SocialCredential otherCredential = saveCredential(otherGuardianId, SocialProvider.APPLE);

		jdbc.update("DELETE FROM guardian WHERE id IN (?, ?)", guardianId, anotherDeletedGuardianId);
		entityManager.clear();

		SocialCredential retained = repository.findById(credential.getId()).orElseThrow();
		assertThat(retained.getGuardianId()).isNull();
		assertThat(retained.getProvider()).isEqualTo(SocialProvider.APPLE);
		assertThat(retained.getEncryptedRefreshToken()).isEqualTo(ENCRYPTED_TOKEN_FIXTURE);
		assertThat(retained.getStatus()).isEqualTo(TEST_STATUS);
		assertThat(repository.findById(anotherCredential.getId()).orElseThrow().getGuardianId()).isNull();
		assertThat(repository.findAllByGuardianId(guardianId)).isEmpty();
		assertThat(repository.findById(otherCredential.getId()).orElseThrow().getGuardianId()).isEqualTo(otherGuardianId);
	}

	@Test
	void 보호자_ID_없이_새로운_소셜_인증_정보를_생성할_수_없다() {
		assertThatThrownBy(() -> new SocialCredential(null, SocialProvider.APPLE, ENCRYPTED_TOKEN_FIXTURE, TEST_STATUS))
				.isInstanceOf(NullPointerException.class);
	}

	private SocialCredential saveCredential(Long guardianId, SocialProvider provider) {
		return repository.saveAndFlush(
				new SocialCredential(guardianId, provider, ENCRYPTED_TOKEN_FIXTURE, TEST_STATUS)
		);
	}

	private Long insertGuardian(SocialProvider provider) {
		return jdbc.queryForObject("""
				INSERT INTO guardian (provider, subject, status, created_at, updated_at)
				VALUES (?, ?, 'ACTIVE', now(), now()) RETURNING id
				""", Long.class, provider.name(), UUID.randomUUID().toString());
	}
}
