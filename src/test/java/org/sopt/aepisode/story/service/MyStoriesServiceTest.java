package org.sopt.aepisode.story.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.global.exception.CommonErrorCode;
import org.sopt.aepisode.global.storage.FileUrlProvider;
import org.sopt.aepisode.story.dto.StoryCursor;
import org.sopt.aepisode.story.dto.response.GetMyStoriesResponse;
import org.sopt.aepisode.story.dto.response.GetMyStoriesResponse.StoryItem;
import org.sopt.aepisode.story.repository.CompletedStory;
import org.sopt.aepisode.story.repository.StoryRepository;
import org.sopt.aepisode.viewing.service.ViewingService;
import org.springframework.data.domain.Limit;

@ExtendWith(MockitoExtension.class)
class MyStoriesServiceTest {

    private static final Long GUARDIAN_ID = 7L;
    private static final Instant COMPLETED_AT = Instant.parse("2026-12-28T06:45:00.123456Z");

    @Mock
    private StoryRepository storyRepository;

    @Mock
    private ViewingService viewingService;

    @Mock
    private FileUrlProvider fileUrlProvider;

    @InjectMocks
    private StoryService storyService;

    @Test
    void 내_동화를_조회하면_표지_주소와_가이드_여부와_한국_시간을_반환한다() {
        when(storyRepository.findCompletedStories(GUARDIAN_ID, Limit.of(3))).thenReturn(List.of(
                new CompletedStory(2L, "노란 우산", "비 오는 날", "uploads/2.webp", COMPLETED_AT),
                new CompletedStory(1L, "작은 화분", "기다리기", null, COMPLETED_AT)));
        when(viewingService.findViewedStoryIds(List.of(2L, 1L))).thenReturn(Set.of(2L));
        when(fileUrlProvider.getUrl("uploads/2.webp")).thenReturn("https://example.com/2");

        GetMyStoriesResponse response = storyService.getMyStories(GUARDIAN_ID, null, 2);

        OffsetDateTime createdAt = OffsetDateTime.parse("2026-12-28T15:45:00+09:00");
        assertThat(response.stories()).containsExactly(
                new StoryItem(2L, "노란 우산", "https://example.com/2", "비 오는 날", true, createdAt),
                new StoryItem(1L, "작은 화분", null, "기다리기", false, createdAt));
    }

    @Test
    void 요청한_개수보다_많으면_요청한_개수만_주고_마지막_동화로_다음_커서를_만든다() {
        when(storyRepository.findCompletedStories(GUARDIAN_ID, Limit.of(3)))
                .thenReturn(List.of(story(3L), story(2L), story(1L)));
        when(viewingService.findViewedStoryIds(List.of(3L, 2L))).thenReturn(Set.of());

        GetMyStoriesResponse response = storyService.getMyStories(GUARDIAN_ID, null, 2);

        assertThat(response.stories()).extracting(StoryItem::storyId).containsExactly(3L, 2L);
        assertThat(response.hasNext()).isTrue();
        assertThat(StoryCursor.decode(response.nextCursor())).isEqualTo(new StoryCursor(COMPLETED_AT, 2L));
    }

    @Test
    void 요청한_개수와_같으면_다음_페이지가_없다() {
        when(storyRepository.findCompletedStories(GUARDIAN_ID, Limit.of(3)))
                .thenReturn(List.of(story(2L), story(1L)));

        GetMyStoriesResponse response = storyService.getMyStories(GUARDIAN_ID, null, 2);

        assertThat(response.stories()).hasSize(2);
        assertThat(response.hasNext()).isFalse();
        assertThat(response.nextCursor()).isNull();
    }

    @Test
    void 커서를_보내면_커서_다음_동화부터_조회한다() {
        String cursor = new StoryCursor(COMPLETED_AT, 5L).encode();
        when(storyRepository.findCompletedStoriesAfter(GUARDIAN_ID, COMPLETED_AT, 5L, Limit.of(3)))
                .thenReturn(List.of(story(4L)));

        GetMyStoriesResponse response = storyService.getMyStories(GUARDIAN_ID, cursor, 2);

        assertThat(response.stories()).extracting(StoryItem::storyId).containsExactly(4L);
    }

    @Test
    void 만든_동화가_없으면_빈_목록을_반환한다() {
        when(storyRepository.findCompletedStories(GUARDIAN_ID, Limit.of(21))).thenReturn(List.of());

        assertThat(storyService.getMyStories(GUARDIAN_ID, null, 20))
                .isEqualTo(new GetMyStoriesResponse(List.of(), null, false));
    }

    @Test
    void 커서가_잘못되면_DB를_조회하지_않고_거부한다() {
        assertThatThrownBy(() -> storyService.getMyStories(GUARDIAN_ID, "%%%", 20))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT));
        verifyNoInteractions(storyRepository, viewingService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " "})
    void 표지_키가_비어_있으면_주소를_만들지_않고_null로_반환한다(String coverKey) {
        when(storyRepository.findCompletedStories(GUARDIAN_ID, Limit.of(21)))
                .thenReturn(List.of(new CompletedStory(1L, "제목", "주제", coverKey, COMPLETED_AT)));

        GetMyStoriesResponse response = storyService.getMyStories(GUARDIAN_ID, null, 20);

        assertThat(response.stories()).extracting(StoryItem::coverImageUrl).containsOnlyNulls();
        verifyNoInteractions(fileUrlProvider);
    }

    private CompletedStory story(Long storyId) {
        return new CompletedStory(storyId, "제목", "주제", null, COMPLETED_AT);
    }
}
