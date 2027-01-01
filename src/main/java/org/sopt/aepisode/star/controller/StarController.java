package org.sopt.aepisode.star.controller;

import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.auth.service.AuthenticatedUserService;
import org.sopt.aepisode.global.response.BaseResponse;
import org.sopt.aepisode.star.dto.GetStarsResponse;
import org.sopt.aepisode.star.service.StarService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/stars")
@RequiredArgsConstructor
public class StarController {

	private final StarService starService;
	private final AuthenticatedUserService authenticatedUserService;

	@GetMapping
	public BaseResponse<GetStarsResponse> getStars() {
		return BaseResponse.success(starService.getStars(authenticatedUserService.getCurrentUserId()));
	}
}
