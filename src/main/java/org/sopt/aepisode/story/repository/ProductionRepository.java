package org.sopt.aepisode.story.repository;

import java.util.Optional;
import org.sopt.aepisode.story.domain.Production;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductionRepository extends JpaRepository<Production, Long> {

    Optional<Production> findByRequestKey(String requestKey);
}
