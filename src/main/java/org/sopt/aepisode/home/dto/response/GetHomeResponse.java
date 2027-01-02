package org.sopt.aepisode.home.dto.response;

import java.util.List;
import org.sopt.aepisode.story.service.HomeStory;

public record GetHomeResponse(
        long starBalance,
        boolean hasMyStory,
        List<StoryItem> stories
) {

    public static GetHomeResponse of(long starBalance, List<HomeStory> stories) {
        return new GetHomeResponse(
                starBalance,
                stories.stream().anyMatch(story -> story.type() == HomeStory.Type.MINE),
                stories.stream().map(StoryItem::from).toList());
    }

    public record StoryItem(
            Long storyId,
            String title,
            String coverImageUrl,
            HomeStory.Type type
    ) {

        private static StoryItem from(HomeStory story) {
            return new StoryItem(story.storyId(), story.title(), story.coverImageUrl(), story.type());
        }
    }
}
