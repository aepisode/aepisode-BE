package org.sopt.aepisode.script.repository;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.sopt.aepisode.script.domain.Script;
import org.sopt.aepisode.script.domain.ScriptStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ScriptRepository extends JpaRepository<Script, Long> {

	Optional<Script> findByIdAndGuardianId(Long id, Long guardianId);

	Optional<Script> findByGuardianIdAndRequestKey(Long guardianId, String requestKey);

	Optional<Script> findByGuardianIdAndStatus(Long guardianId, ScriptStatus status);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Script> findForUpdateById(Long id);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Script> findForUpdateByIdAndGuardianId(Long id, Long guardianId);

	@Modifying
	@Query("DELETE FROM Script s WHERE s.guardianId = :guardianId AND s.id <> :keepId")
	void deleteOthers(@Param("guardianId") Long guardianId, @Param("keepId") Long keepId);
}
