package org.sopt.aepisode.auth.repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.sopt.aepisode.auth.domain.AuthSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuthSessionRepository extends JpaRepository<AuthSession, UUID> {

	Optional<AuthSession> findByIdAndGuardianId(UUID id, Long guardianId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select s from AuthSession s where s.id = :sessionId")
	Optional<AuthSession> findByIdForUpdate(@Param("sessionId") UUID sessionId);

	List<AuthSession> findAllByGuardianIdAndRevokedAtIsNull(Long guardianId);
}
