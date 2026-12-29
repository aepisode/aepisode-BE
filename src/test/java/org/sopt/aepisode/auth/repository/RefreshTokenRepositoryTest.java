package org.sopt.aepisode.auth.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.sopt.aepisode.auth.domain.AuthSession;
import org.sopt.aepisode.auth.domain.RefreshToken;
import org.sopt.aepisode.auth.domain.RefreshTokenStatus;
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
class RefreshTokenRepositoryTest {

	@Autowired
	private RefreshTokenRepository repository;

	@Autowired
	private AuthSessionRepository sessionRepository;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private EntityManager entityManager;

	@Test
	void Refresh_Token을_저장하면_해시로_조회할_수_있다() {
		UUID sessionId = saveSession();
		String tokenHash = generateTokenHash();
		Instant issuedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		Instant expiresAt = issuedAt.plus(1, ChronoUnit.HOURS);

		RefreshToken token = repository.saveAndFlush(new RefreshToken(sessionId, tokenHash, issuedAt, expiresAt));
		entityManager.clear();

		RefreshToken savedToken = repository.findByTokenHash(tokenHash).orElseThrow();
		assertThat(savedToken.getId()).isEqualTo(token.getId()).isNotNull();
		assertThat(savedToken.getSessionId()).isEqualTo(sessionId);
		assertThat(savedToken.getTokenHash()).isEqualTo(tokenHash);
		assertThat(savedToken.getStatus()).isEqualTo(RefreshTokenStatus.ACTIVE);
		assertThat(savedToken.getIssuedAt()).isEqualTo(issuedAt);
		assertThat(savedToken.getExpiresAt()).isEqualTo(expiresAt);
		assertThat(savedToken.getUsedAt()).isNull();
		assertThat(savedToken.getRotationRequestId()).isNull();
		assertThat(savedToken.getReuseDetectedAt()).isNull();
		assertThat(savedToken.getReplacedById()).isNull();
		assertThat(repository.findByTokenHash(generateTokenHash())).isEmpty();
	}

	@Test
	void 세션과_상태가_일치하는_Refresh_Token만_조회된다() {
		UUID sessionId = saveSession();
		RefreshToken usedToken = saveToken(sessionId, generateTokenHash());
		jdbc.update("""
				UPDATE refresh_token SET status = 'USED', used_at = issued_at
				WHERE id = ?
				""", usedToken.getId());
		entityManager.clear();

		RefreshToken activeToken = saveToken(sessionId, generateTokenHash());
		saveToken(saveSession(), generateTokenHash());
		entityManager.clear();

		assertThat(repository.findAllBySessionIdAndStatus(sessionId, RefreshTokenStatus.ACTIVE))
				.extracting(RefreshToken::getId)
				.containsExactly(activeToken.getId());
		assertThat(repository.findAllBySessionIdAndStatus(sessionId, RefreshTokenStatus.USED))
				.extracting(RefreshToken::getId)
				.containsExactly(usedToken.getId());
		assertThat(repository.findByTokenHash(usedToken.getTokenHash()))
				.get()
				.extracting(RefreshToken::getStatus)
				.isEqualTo(RefreshTokenStatus.USED);
	}

	@Test
	void 같은_세션에_활성_Refresh_Token을_중복_저장할_수_없다() {
		UUID sessionId = saveSession();
		saveToken(sessionId, generateTokenHash());

		assertThatThrownBy(() -> saveToken(sessionId, generateTokenHash()))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("uq_active_refresh_token");
	}

	@Test
	void 동일한_Refresh_Token_해시는_중복_저장할_수_없다() {
		String tokenHash = generateTokenHash();
		saveToken(saveSession(), tokenHash);
		UUID otherSessionId = saveSession();

		assertThatThrownBy(() -> saveToken(otherSessionId, tokenHash))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("uk_refresh_token_hash");
	}

	@Test
	void 존재하지_않는_세션의_Refresh_Token은_저장할_수_없다() {
		assertThatThrownBy(() -> saveToken(UUID.randomUUID(), generateTokenHash()))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("fk_refresh_token_session");
	}

	private RefreshToken saveToken(UUID sessionId, String tokenHash) {
		Instant issuedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		return repository.saveAndFlush(new RefreshToken(sessionId, tokenHash, issuedAt, issuedAt.plus(1, ChronoUnit.HOURS)));
	}

	private UUID saveSession() {
		Long guardianId = jdbc.queryForObject("""
				INSERT INTO guardian (provider, subject, status, created_at, updated_at)
				VALUES ('GOOGLE', ?, 'ACTIVE', now(), now()) RETURNING id
				""", Long.class, UUID.randomUUID().toString());

		return sessionRepository.saveAndFlush(new AuthSession(guardianId, Instant.now().plus(1, ChronoUnit.HOURS))).getId();
	}

	private String generateTokenHash() {
		return UUID.randomUUID().toString().replace("-", "").repeat(2);
	}
}
