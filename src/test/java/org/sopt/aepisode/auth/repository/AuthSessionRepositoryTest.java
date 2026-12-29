package org.sopt.aepisode.auth.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.sopt.aepisode.auth.domain.AuthSession;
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
class AuthSessionRepositoryTest {

	private static final ZoneId SERVICE_ZONE = ZoneId.of("Asia/Seoul");

	@Autowired
	private AuthSessionRepository repository;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private EntityManager entityManager;

	@Test
	void 로그인_세션을_저장하면_UUID와_생성_및_수정_시각이_기록된다() {
		jdbc.execute("SET LOCAL TIME ZONE 'UTC'");
		Long guardianId = insertGuardian();
		Instant beforeSave = Instant.now().truncatedTo(ChronoUnit.MILLIS);
		Instant expiresAt = beforeSave.truncatedTo(ChronoUnit.SECONDS).plus(1, ChronoUnit.HOURS);

		AuthSession session = repository.saveAndFlush(new AuthSession(guardianId, expiresAt));
		Instant afterSave = Instant.now();
		entityManager.clear();

		AuthSession savedSession = repository.findById(session.getId()).orElseThrow();
		assertThat(savedSession.getId()).isNotNull();
		assertThat(savedSession.getGuardianId()).isEqualTo(guardianId);
		assertThat(savedSession.getExpiresAt()).isEqualTo(expiresAt);
		Instant createdAt = savedSession.getCreatedAt().atZone(SERVICE_ZONE).toInstant();
		assertThat(createdAt).isBetween(beforeSave, afterSave);
		assertThat(createdAt).isBefore(expiresAt);
		assertThat(savedSession.getUpdatedAt()).isEqualTo(savedSession.getCreatedAt());
		assertThat(savedSession.getRevokedAt()).isNull();
		assertThat(savedSession.getRevokeReason()).isNull();

		LocalDateTime storedCreatedAt = jdbc.queryForObject("""
				SELECT created_at AT TIME ZONE 'UTC' FROM auth_session WHERE id = ?
				""", LocalDateTime.class, session.getId());
		assertThat(storedCreatedAt).isEqualTo(LocalDateTime.ofInstant(createdAt, ZoneOffset.UTC));
	}

	@Test
	void 세션_소유자가_일치할_때만_로그인_세션을_조회할_수_있다() {
		Long guardianId = insertGuardian();
		Long otherGuardianId = insertGuardian();
		AuthSession session = saveSession(guardianId);
		entityManager.clear();

		assertThat(repository.findByIdAndGuardianId(session.getId(), guardianId)).isPresent();
		assertThat(repository.findByIdAndGuardianId(session.getId(), otherGuardianId)).isEmpty();
	}

	@Test
	void 보호자별_폐기되지_않은_세션을_모두_조회할_수_있다() {
		Long guardianId = insertGuardian();
		AuthSession firstSession = saveSession(guardianId);
		AuthSession secondSession = saveSession(guardianId);
		AuthSession revokedSession = saveSession(guardianId);
		saveSession(insertGuardian());

		jdbc.update("""
				UPDATE auth_session SET revoked_at = created_at, revoke_reason = 'LOGOUT'
				WHERE id = ?
				""", revokedSession.getId());
		entityManager.clear();

		assertThat(repository.findAllByGuardianIdAndRevokedAtIsNull(guardianId))
				.extracting(AuthSession::getId)
				.containsExactlyInAnyOrder(firstSession.getId(), secondSession.getId());
		AuthSession savedRevokedSession = repository.findById(revokedSession.getId()).orElseThrow();
		assertThat(savedRevokedSession.getRevokedAt())
				.isEqualTo(savedRevokedSession.getCreatedAt().atZone(SERVICE_ZONE).toInstant());
		assertThat(savedRevokedSession.getRevokeReason()).isEqualTo("LOGOUT");
	}

	@Test
	void 존재하지_않는_보호자의_로그인_세션은_저장할_수_없다() {
		assertThatThrownBy(() -> saveSession(Long.MIN_VALUE))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("fk_auth_session_guardian");
	}

	private AuthSession saveSession(Long guardianId) {
		return repository.saveAndFlush(new AuthSession(guardianId, Instant.now().plus(1, ChronoUnit.HOURS)));
	}

	private Long insertGuardian() {
		return jdbc.queryForObject("""
				INSERT INTO guardian (provider, subject, status, created_at, updated_at)
				VALUES ('GOOGLE', ?, 'ACTIVE', now(), now()) RETURNING id
				""", Long.class, UUID.randomUUID().toString());
	}
}
