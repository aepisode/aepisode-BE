package org.sopt.aepisode.story.service;

import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.global.storage.FileUrlProvider;
import org.sopt.aepisode.story.domain.Story;
import org.sopt.aepisode.story.dto.StoryCursor;
import org.sopt.aepisode.story.dto.response.GetMyStoriesResponse;
import org.sopt.aepisode.story.dto.response.GetRecommendedStoriesResponse;
import org.sopt.aepisode.story.dto.response.GetRecommendedStoriesResponse.StoryItem;
import org.sopt.aepisode.story.repository.CompletedStory;
import org.sopt.aepisode.story.repository.StoryRepository;
import org.sopt.aepisode.viewing.service.ViewingService;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class StoryService {

    private static final Limit RECOMMENDED_STORY_LIMIT = Limit.of(10);
    private static final ZoneId KOREA_ZONE = ZoneId.of("Asia/Seoul");
    private static final int HOME_STORY_COUNT = 3;

    private final StoryRepository storyRepository;
    private final ViewingService viewingService;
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

    // 추천 동화 목록과 같은 이유로 메서드 전체를 트랜잭션으로 묶지 않는다.
    public GetMyStoriesResponse getMyStories(Long guardianId, String cursor, int size) {
        // 다음 페이지가 있는지 알기 위해 한 편을 더 조회한다.
        List<CompletedStory> found = findCompletedStories(guardianId, cursor, Limit.of(size + 1));
        boolean hasNext = found.size() > size;
        List<CompletedStory> page = hasNext ? found.subList(0, size) : found;

        Set<Long> viewedStoryIds = viewingService.findViewedStoryIds(
                page.stream().map(CompletedStory::storyId).toList());
        List<GetMyStoriesResponse.StoryItem> stories = page.stream()
                .map(story -> toMyStoryItem(story, viewedStoryIds.contains(story.storyId())))
                .toList();
        return new GetMyStoriesResponse(stories, hasNext ? toCursor(page.getLast()) : null, hasNext);
    }

    // 내 동화를 최신순으로 먼저 담고, 3편보다 적으면 남은 자리를 추천 동화로 채운다.
    // 추천 동화 목록과 같은 이유로 메서드 전체를 트랜잭션으로 묶지 않는다.
    public List<HomeStory> getHomeStories(Long guardianId) {
        List<HomeStory> stories = new ArrayList<>();
        storyRepository.findCompletedStories(guardianId, Limit.of(HOME_STORY_COUNT))
                .forEach(story -> stories.add(new HomeStory(
                        story.storyId(), story.title(), toCoverImageUrl(story.coverKey()), HomeStory.Type.MINE)));

        int remaining = HOME_STORY_COUNT - stories.size();
        if (remaining > 0) {
            storyRepository.findPublishedRecommendedStories(Instant.now(), Limit.of(remaining))
                    .forEach(story -> stories.add(new HomeStory(
                            story.getId(), story.getTitle(), toCoverImageUrl(story.getCoverKey()),
                            HomeStory.Type.RECOMMENDED)));
        }
        return List.copyOf(stories);
    }

    private List<CompletedStory> findCompletedStories(Long guardianId, String cursor, Limit limit) {
        if (cursor == null) {
            return storyRepository.findCompletedStories(guardianId, limit);
        }
        StoryCursor storyCursor = StoryCursor.decode(cursor);
        return storyRepository.findCompletedStoriesAfter(
                guardianId, storyCursor.completedAt(), storyCursor.storyId(), limit);
    }

    private String toCursor(CompletedStory story) {
        return new StoryCursor(story.completedAt(), story.storyId()).encode();
    }

    private StoryItem toStoryItem(Story story) {
        return new StoryItem(story.getId(), story.getTitle(), toCoverImageUrl(story.getCoverKey()), story.getTopic());
    }

    private GetMyStoriesResponse.StoryItem toMyStoryItem(CompletedStory story, boolean guideAvailable) {
        // 앱에 따라 소수점 이하 초를 읽지 못할 수 있어 명세의 예시처럼 초까지만 보낸다.
        OffsetDateTime createdAt = story.completedAt()
                .truncatedTo(ChronoUnit.SECONDS)
                .atZone(KOREA_ZONE)
                .toOffsetDateTime();
        return new GetMyStoriesResponse.StoryItem(
                story.storyId(),
                story.title(),
                toCoverImageUrl(story.coverKey()),
                story.topic(),
                guideAvailable,
                createdAt);
    }

    private String toCoverImageUrl(String coverKey) {
        return StringUtils.hasText(coverKey) ? fileUrlProvider.getUrl(coverKey) : null;
    }
}
