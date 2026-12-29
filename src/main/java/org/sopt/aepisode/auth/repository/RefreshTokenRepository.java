package org.sopt.aepisode.auth.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.sopt.aepisode.auth.domain.RefreshToken;
import org.sopt.aepisode.auth.domain.RefreshTokenStatus;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

	Optional<RefreshToken> findByTokenHash(String tokenHash);

	List<RefreshToken> findAllBySessionIdAndStatus(UUID sessionId, RefreshTokenStatus status);
}
