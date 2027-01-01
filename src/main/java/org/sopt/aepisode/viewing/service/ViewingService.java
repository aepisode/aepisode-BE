package org.sopt.aepisode.viewing.service;

import java.util.Collection;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.viewing.repository.ViewingRepository;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ViewingService {

    private final ViewingRepository viewingRepository;

    // 감상 기록은 행동을 고른 순간에 생기므로, 기록이 있으면 끝까지 보지 않았어도 고른 것으로 본다.
    // 동화의 주인은 확인하지 않는다. 호출하는 쪽에서 볼 수 있는 동화의 ID만 넘겨야 한다.
    public Set<Long> findViewedStoryIds(Collection<Long> storyIds) {
        if (storyIds.isEmpty()) {
            return Set.of();
        }
        return viewingRepository.findViewedStoryIds(storyIds);
    }
}
