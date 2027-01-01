package org.sopt.aepisode.story.repository;

import java.time.Instant;

public record CompletedStory(
        Long storyId,
        String title,
        String topic,
        String coverKey,
        Instant completedAt
) {
}
