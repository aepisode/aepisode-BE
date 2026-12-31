package org.sopt.aepisode.story.controller;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.auth.service.AuthenticatedUserService;
import org.sopt.aepisode.global.response.BaseResponse;
import org.sopt.aepisode.story.dto.response.GetMyStoriesResponse;
import org.sopt.aepisode.story.dto.response.GetRecommendedStoriesResponse;
import org.sopt.aepisode.story.service.StoryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/stories")
@RequiredArgsConstructor
public class StoryController {

    private final StoryService storyService;
    private final AuthenticatedUserService authenticatedUserService;

    @GetMapping
    public BaseResponse<GetMyStoriesResponse> getMyStories(
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20")
            @Min(value = 1, message = "조회 개수는 1개 이상이어야 합니다.")
            @Max(value = 50, message = "조회 개수는 50개 이하여야 합니다.")
            int size
    ) {
        Long guardianId = authenticatedUserService.getCurrentUserId();
        return BaseResponse.success(storyService.getMyStories(guardianId, cursor, size));
    }

    @GetMapping("/recommended")
    public BaseResponse<GetRecommendedStoriesResponse> getRecommendedStories() {
        return BaseResponse.success(storyService.getRecommendedStories());
    }
}
