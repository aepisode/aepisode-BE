package org.sopt.aepisode.auth.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.sopt.aepisode.auth.domain.AuthSession;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuthSessionRepository extends JpaRepository<AuthSession, UUID> {

	Optional<AuthSession> findByIdAndGuardianId(UUID id, Long guardianId);

	List<AuthSession> findAllByGuardianIdAndRevokedAtIsNull(Long guardianId);
}
