package org.sopt.aepisode.guardian.repository;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.sopt.aepisode.guardian.domain.Guardian;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GuardianRepository extends JpaRepository<Guardian, Long> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Guardian> findForUpdateByProviderAndSubject(String provider, String subject);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select g from Guardian g where g.id = :guardianId")
	Optional<Guardian> findForUpdateById(@Param("guardianId") Long guardianId);

	@Modifying
	@Query(value = """
			INSERT INTO guardian (provider, subject, login_email, status, created_at, updated_at)
			VALUES (:provider, :subject, :loginEmail, :status, now(), now())
			ON CONFLICT (provider, subject) DO NOTHING
			""", nativeQuery = true)
	int insertIfAbsent(
			@Param("provider") String provider,
			@Param("subject") String subject,
			@Param("loginEmail") String loginEmail,
			@Param("status") String status
	);
}
