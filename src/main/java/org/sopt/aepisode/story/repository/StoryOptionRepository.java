package org.sopt.aepisode.story.repository;

import org.sopt.aepisode.story.domain.StoryOption;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StoryOptionRepository extends JpaRepository<StoryOption, Long> {
}
