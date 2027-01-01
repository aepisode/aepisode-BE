package org.sopt.aepisode.story.repository;

import org.sopt.aepisode.story.domain.Scene;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SceneRepository extends JpaRepository<Scene, Long> {
}
