package org.sopt.aepisode.auth.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.sopt.aepisode.auth.domain.RefreshToken;
import org.sopt.aepisode.auth.domain.RefreshTokenStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

	Optional<RefreshToken> findByTokenHash(String tokenHash);

	@Query("select r.sessionId from RefreshToken r where r.tokenHash = :tokenHash")
	Optional<UUID> findSessionIdByTokenHash(@Param("tokenHash") String tokenHash);

	boolean existsBySessionIdAndRotationRequestId(UUID sessionId, UUID rotationRequestId);

	List<RefreshToken> findAllBySessionIdAndStatus(UUID sessionId, RefreshTokenStatus status);

	List<RefreshToken> findAllBySessionIdInAndStatus(List<UUID> sessionIds, RefreshTokenStatus status);
}
