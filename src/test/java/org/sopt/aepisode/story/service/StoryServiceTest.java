package org.sopt.aepisode.story.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.sopt.aepisode.global.storage.FileUrlProvider;
import org.sopt.aepisode.story.domain.Story;
import org.sopt.aepisode.story.dto.response.GetRecommendedStoriesResponse.StoryItem;
import org.sopt.aepisode.story.repository.StoryRepository;
import org.sopt.aepisode.viewing.service.ViewingService;
import org.springframework.data.domain.Limit;

@ExtendWith(MockitoExtension.class)
class StoryServiceTest {

    @Mock
    private StoryRepository storyRepository;

    @Mock
    private ViewingService viewingService;

    @Mock
    private FileUrlProvider fileUrlProvider;

    @InjectMocks
    private StoryService storyService;

    @Test
    void 추천_동화를_최대_10편_조회해_순서대로_표지_주소와_함께_반환한다() {
        Story first = story(20L, "노란 우산", "비 오는 날", "uploads/stories/20/cover.webp");
        Story second = story(3L, "작은 화분", "기다리기", "uploads/stories/3/cover.webp");
        stubRecommendedStories(first, second);
        when(fileUrlProvider.getUrl("uploads/stories/20/cover.webp")).thenReturn("https://example.com/20");
        when(fileUrlProvider.getUrl("uploads/stories/3/cover.webp")).thenReturn("https://example.com/3");

        assertThat(storyService.getRecommendedStories().stories()).containsExactly(
                new StoryItem(20L, "노란 우산", "https://example.com/20", "비 오는 날"),
                new StoryItem(3L, "작은 화분", "https://example.com/3", "기다리기"));
    }

    @Test
    void 표지가_없으면_주소를_만들지_않고_null을_반환한다() {
        Story story = story(3L, "작은 화분", "기다리기", null);
        stubRecommendedStories(story);

        assertThat(storyService.getRecommendedStories().stories())
                .containsExactly(new StoryItem(3L, "작은 화분", null, "기다리기"));
        verifyNoInteractions(fileUrlProvider);
    }

    @Test
    void 추천_동화가_없으면_빈_목록을_반환한다() {
        stubRecommendedStories();

        assertThat(storyService.getRecommendedStories().stories()).isEmpty();
    }

    private void stubRecommendedStories(Story... stories) {
        when(storyRepository.findPublishedRecommendedStories(any(Instant.class), eq(Limit.of(10))))
                .thenReturn(List.of(stories));
    }

    private Story story(Long id, String title, String topic, String coverKey) {
        Story story = mock(Story.class);
        when(story.getId()).thenReturn(id);
        when(story.getTitle()).thenReturn(title);
        when(story.getTopic()).thenReturn(topic);
        when(story.getCoverKey()).thenReturn(coverKey);
        return story;
    }
}
