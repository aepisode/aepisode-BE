package org.sopt.aepisode.story.controller;

import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.global.response.BaseResponse;
import org.sopt.aepisode.story.dto.response.GetRecommendedStoriesResponse;
import org.sopt.aepisode.story.service.StoryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/stories")
@RequiredArgsConstructor
public class StoryController {

    private final StoryService storyService;

    @GetMapping("/recommended")
    public BaseResponse<GetRecommendedStoriesResponse> getRecommendedStories() {
        return BaseResponse.success(storyService.getRecommendedStories());
    }
}
