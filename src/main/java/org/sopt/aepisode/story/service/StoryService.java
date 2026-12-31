package org.sopt.aepisode.story.service;

import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.global.storage.FileUrlProvider;
import org.sopt.aepisode.story.domain.Story;
import org.sopt.aepisode.story.dto.response.GetRecommendedStoriesResponse;
import org.sopt.aepisode.story.dto.response.GetRecommendedStoriesResponse.StoryItem;
import org.sopt.aepisode.story.repository.StoryRepository;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class StoryService {

    private static final Limit RECOMMENDED_STORY_LIMIT = Limit.of(10);

    private final StoryRepository storyRepository;
    private final FileUrlProvider fileUrlProvider;

    // 서명 주소를 만들 때 AWS 인증 정보를 네트워크로 가져올 수 있다.
    // 그동안 DB 연결을 붙잡지 않도록 메서드 전체를 트랜잭션으로 묶지 않는다.
    public GetRecommendedStoriesResponse getRecommendedStories() {
        List<StoryItem> stories = storyRepository
                .findPublishedRecommendedStories(Instant.now(), RECOMMENDED_STORY_LIMIT)
                .stream()
                .map(this::toStoryItem)
                .toList();
        return new GetRecommendedStoriesResponse(stories);
    }

    private StoryItem toStoryItem(Story story) {
        String coverKey = story.getCoverKey();
        String coverImageUrl = coverKey == null ? null : fileUrlProvider.getUrl(coverKey);
        return new StoryItem(story.getId(), story.getTitle(), coverImageUrl, story.getTopic());
    }
}
