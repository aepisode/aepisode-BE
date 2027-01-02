package org.sopt.aepisode.story.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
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
import org.sopt.aepisode.story.repository.CompletedStory;
import org.sopt.aepisode.story.repository.StoryRepository;
import org.sopt.aepisode.story.service.HomeStory.Type;
import org.sopt.aepisode.viewing.service.ViewingService;
import org.springframework.data.domain.Limit;

@ExtendWith(MockitoExtension.class)
class HomeStoriesServiceTest {

    private static final Long GUARDIAN_ID = 7L;
    private static final Instant COMPLETED_AT = Instant.parse("2026-12-28T06:45:00Z");

    @Mock
    private StoryRepository storyRepository;

    @Mock
    private ViewingService viewingService;

    @Mock
    private FileUrlProvider fileUrlProvider;

    @InjectMocks
    private StoryService storyService;

    @Test
    void 내_동화가_3편이면_내_동화만_순서대로_주고_추천_동화를_조회하지_않는다() {
        stubMyStories(myStory(9L, null), myStory(8L, null), myStory(7L, null));

        assertThat(storyService.getHomeStories(GUARDIAN_ID)).containsExactly(
                new HomeStory(9L, "내 동화 9", null, Type.MINE),
                new HomeStory(8L, "내 동화 8", null, Type.MINE),
                new HomeStory(7L, "내 동화 7", null, Type.MINE));
        verify(storyRepository, never()).findPublishedRecommendedStories(any(), any());
    }

    @Test
    void 내_동화가_3편보다_적으면_남은_자리만_추천_동화로_채운다() {
        stubMyStories(myStory(9L, "uploads/9.webp"));
        List<Story> recommended = List.of(recommendedStory(3L, "uploads/3.webp"), recommendedStory(2L, null));
        stubRecommendedStories(2, recommended);
        when(fileUrlProvider.getUrl("uploads/9.webp")).thenReturn("https://example.com/9");
        when(fileUrlProvider.getUrl("uploads/3.webp")).thenReturn("https://example.com/3");

        assertThat(storyService.getHomeStories(GUARDIAN_ID)).containsExactly(
                new HomeStory(9L, "내 동화 9", "https://example.com/9", Type.MINE),
                new HomeStory(3L, "추천 동화 3", "https://example.com/3", Type.RECOMMENDED),
                new HomeStory(2L, "추천 동화 2", null, Type.RECOMMENDED));
    }

    @Test
    void 내_동화가_없으면_추천_동화_3편을_준다() {
        stubMyStories();
        List<Story> recommended =
                List.of(recommendedStory(3L, null), recommendedStory(2L, null), recommendedStory(1L, null));
        stubRecommendedStories(3, recommended);

        assertThat(storyService.getHomeStories(GUARDIAN_ID)).containsExactly(
                new HomeStory(3L, "추천 동화 3", null, Type.RECOMMENDED),
                new HomeStory(2L, "추천 동화 2", null, Type.RECOMMENDED),
                new HomeStory(1L, "추천 동화 1", null, Type.RECOMMENDED));
    }

    @Test
    void 추천_동화가_모자라면_있는_만큼만_준다() {
        stubMyStories(myStory(9L, null));
        stubRecommendedStories(2, List.of());

        assertThat(storyService.getHomeStories(GUARDIAN_ID))
                .containsExactly(new HomeStory(9L, "내 동화 9", null, Type.MINE));
    }

    private void stubMyStories(CompletedStory... stories) {
        when(storyRepository.findCompletedStories(GUARDIAN_ID, Limit.of(3))).thenReturn(List.of(stories));
    }

    private void stubRecommendedStories(int limit, List<Story> stories) {
        when(storyRepository.findPublishedRecommendedStories(any(Instant.class), eq(Limit.of(limit))))
                .thenReturn(stories);
    }

    private CompletedStory myStory(Long id, String coverKey) {
        return new CompletedStory(id, "내 동화 " + id, "주제", coverKey, COMPLETED_AT);
    }

    private Story recommendedStory(Long id, String coverKey) {
        Story story = mock(Story.class);
        when(story.getId()).thenReturn(id);
        when(story.getTitle()).thenReturn("추천 동화 " + id);
        when(story.getCoverKey()).thenReturn(coverKey);
        return story;
    }
}
