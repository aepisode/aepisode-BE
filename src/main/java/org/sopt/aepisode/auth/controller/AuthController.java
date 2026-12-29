package org.sopt.aepisode.auth.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.auth.dto.TokenPair;
import org.sopt.aepisode.auth.dto.TokenReissueRequest;
import org.sopt.aepisode.auth.service.TokenReissueService;
import org.sopt.aepisode.global.response.BaseResponse;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

	private final TokenReissueService tokenReissueService;

	@PostMapping(value = "/token/refresh", consumes = MediaType.APPLICATION_JSON_VALUE)
	public BaseResponse<TokenPair> reissue(@Valid @RequestBody TokenReissueRequest request) {
		return BaseResponse.success(tokenReissueService.reissue(request.refreshToken(), request.requestId()));
	}
}
