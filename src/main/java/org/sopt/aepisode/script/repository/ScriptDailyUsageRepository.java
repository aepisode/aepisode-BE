package org.sopt.aepisode.script.repository;

import java.time.LocalDate;
import java.util.Optional;
import org.sopt.aepisode.script.domain.ScriptDailyUsage;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface ScriptDailyUsageRepository extends Repository<ScriptDailyUsage, Long> {

	Optional<ScriptDailyUsage> findByGuardianIdAndUsageDate(Long guardianId, LocalDate usageDate);

	@Modifying
	@Query(value = """
			INSERT INTO script_daily_usage (guardian_id, usage_date, generation_count, created_at, updated_at)
			VALUES (:guardianId, :usageDate, 1, now(), now())
			ON CONFLICT (guardian_id, usage_date)
			DO UPDATE SET generation_count = script_daily_usage.generation_count + 1, updated_at = now()
			""", nativeQuery = true)
	void increase(@Param("guardianId") Long guardianId, @Param("usageDate") LocalDate usageDate);
}
