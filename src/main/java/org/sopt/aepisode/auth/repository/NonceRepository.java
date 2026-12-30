package org.sopt.aepisode.auth.repository;

import java.time.Instant;
import org.sopt.aepisode.auth.domain.Nonce;
import org.sopt.aepisode.auth.domain.SocialProvider;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NonceRepository extends JpaRepository<Nonce, String> {

	boolean existsByNonceHashAndProviderAndExpiresAtAfter(String nonceHash, SocialProvider provider, Instant now);

	// 조회 후 삭제하면 동시 요청에서 중복 소비될 수 있으므로 조건 확인과 삭제를 단일 쿼리로 수행한다.
	@Modifying
	@Query("""
			delete from Nonce n
			where n.nonceHash = :nonceHash and n.provider = :provider and n.expiresAt > :now
			""")
	int consume(
			@Param("nonceHash") String nonceHash,
			@Param("provider") SocialProvider provider,
			@Param("now") Instant now
	);

	@Modifying
	@Query("delete from Nonce n where n.expiresAt <= :now")
	int deleteExpired(@Param("now") Instant now);
}
