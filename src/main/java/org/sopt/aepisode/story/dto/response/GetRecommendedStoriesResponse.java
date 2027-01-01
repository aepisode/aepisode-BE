package org.sopt.aepisode.story.dto.response;

import java.util.List;

public record GetRecommendedStoriesResponse(
        List<StoryItem> stories
) {
    public record StoryItem(
            Long storyId,
            String title,
            String coverImageUrl,
            String topic
    ) {}
}
