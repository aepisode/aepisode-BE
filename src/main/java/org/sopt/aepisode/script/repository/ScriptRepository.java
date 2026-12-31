package org.sopt.aepisode.script.repository;

import jakarta.persistence.LockModeType;
import java.time.Instant;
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

	// 확인과 표시를 한 문장으로 처리해야 같은 작업이 동시에 두 번 와도 한 번만 시작한다.
	@Modifying
	@Query("""
			UPDATE Script s SET s.startedAt = :now
			WHERE s.id = :id AND s.status = org.sopt.aepisode.script.domain.ScriptStatus.GENERATING
			AND s.startedAt IS NULL
			""")
	int markStarted(@Param("id") Long id, @Param("now") Instant now);

	@Modifying
	@Query("DELETE FROM Script s WHERE s.guardianId = :guardianId AND s.id <> :keepId")
	void deleteOthers(@Param("guardianId") Long guardianId, @Param("keepId") Long keepId);
}
