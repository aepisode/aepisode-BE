package org.sopt.aepisode.home.controller;

import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.auth.service.AuthenticatedUserService;
import org.sopt.aepisode.global.response.BaseResponse;
import org.sopt.aepisode.home.dto.response.GetHomeResponse;
import org.sopt.aepisode.home.service.HomeService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/home")
@RequiredArgsConstructor
public class HomeController {

    private final HomeService homeService;
    private final AuthenticatedUserService authenticatedUserService;

    @GetMapping
    public BaseResponse<GetHomeResponse> getHome() {
        return BaseResponse.success(homeService.getHome(authenticatedUserService.getCurrentUserId()));
    }
}
