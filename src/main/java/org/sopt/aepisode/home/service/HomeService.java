package org.sopt.aepisode.home.service;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.home.dto.response.GetHomeResponse;
import org.sopt.aepisode.star.service.StarService;
import org.sopt.aepisode.story.service.HomeStory;
import org.sopt.aepisode.story.service.StoryService;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class HomeService {

    private final StarService starService;
    private final StoryService storyService;

    // @Transactional을 붙이지 않는다. 붙이면 표지 주소를 만드느라 AWS를 기다리는 동안에도
    // DB 연결과 보호자 행 잠금(별 지급 때 건다)이 풀리지 않아 다른 요청까지 기다리게 된다.
    public GetHomeResponse getHome(Long guardianId) {
        long starBalance = starService.getStars(guardianId).balance();
        List<HomeStory> stories = storyService.getHomeStories(guardianId);
        return GetHomeResponse.of(starBalance, stories);
    }
}
