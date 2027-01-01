package org.sopt.aepisode.viewing.repository;

import java.util.Collection;
import java.util.Set;
import org.sopt.aepisode.viewing.domain.Viewing;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ViewingRepository extends JpaRepository<Viewing, Long> {

    @Query("select distinct v.storyId from Viewing v where v.storyId in :storyIds")
    Set<Long> findViewedStoryIds(@Param("storyIds") Collection<Long> storyIds);
}
