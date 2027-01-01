package org.sopt.aepisode.viewing.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.sopt.aepisode.viewing.repository.ViewingRepository;

@ExtendWith(MockitoExtension.class)
class ViewingServiceTest {

    @Mock
    private ViewingRepository viewingRepository;

    @InjectMocks
    private ViewingService viewingService;

    @Test
    void 동화_ID를_넘기면_감상_기록이_있는_ID를_반환한다() {
        when(viewingRepository.findViewedStoryIds(List.of(1L, 2L))).thenReturn(Set.of(2L));

        assertThat(viewingService.findViewedStoryIds(List.of(1L, 2L))).containsExactly(2L);
    }

    @Test
    void 동화_ID가_없으면_DB를_조회하지_않고_빈_결과를_반환한다() {
        assertThat(viewingService.findViewedStoryIds(List.of())).isEmpty();
        verifyNoInteractions(viewingRepository);
    }
}
