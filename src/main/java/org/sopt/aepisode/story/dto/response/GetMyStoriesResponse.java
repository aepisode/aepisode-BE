package org.sopt.aepisode.story.dto.response;

import java.time.OffsetDateTime;
import java.util.List;

public record GetMyStoriesResponse(
        List<StoryItem> stories,
        String nextCursor,
        boolean hasNext
) {
    public record StoryItem(
            Long storyId,
            String title,
            String coverImageUrl,
            String topic,
            boolean guideAvailable,
            OffsetDateTime createdAt
    ) {}
}
