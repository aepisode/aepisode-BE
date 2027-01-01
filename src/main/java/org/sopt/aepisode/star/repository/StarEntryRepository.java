package org.sopt.aepisode.star.repository;

import org.sopt.aepisode.star.domain.StarEntry;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface StarEntryRepository extends Repository<StarEntry, Long> {

	StarEntry save(StarEntry entry);

	boolean existsByEventKey(String eventKey);

	@Query("SELECT COALESCE(SUM(s.delta), 0) FROM StarEntry s WHERE s.guardianId = :guardianId")
	long sumDeltaByGuardianId(@Param("guardianId") Long guardianId);
}
