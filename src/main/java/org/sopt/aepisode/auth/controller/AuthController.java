package org.sopt.aepisode.auth.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.auth.dto.LogoutRequest;
import org.sopt.aepisode.auth.dto.TokenPair;
import org.sopt.aepisode.auth.dto.TokenReissueRequest;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.auth.service.AuthSessionService;
import org.sopt.aepisode.auth.service.TokenReissueService;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.global.response.BaseResponse;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

	private final TokenReissueService tokenReissueService;
	private final AuthSessionService authSessionService;

	@PostMapping(value = "/token/refresh", consumes = MediaType.APPLICATION_JSON_VALUE)
	public BaseResponse<TokenPair> reissue(@Valid @RequestBody TokenReissueRequest request) {
		return BaseResponse.success(tokenReissueService.reissue(request.refreshToken(), request.requestId()));
	}

	@PostMapping(value = "/logout", consumes = MediaType.APPLICATION_JSON_VALUE)
	public BaseResponse<Void> logout(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody LogoutRequest request) {
		if (jwt == null) {
			throw new BusinessException(AuthErrorCode.AUTHENTICATION_REQUIRED);
		}

		authSessionService.logout(Long.valueOf(jwt.getSubject()), UUID.fromString(jwt.getClaimAsString("sid")),
				request.refreshToken());
		return BaseResponse.success();
	}
}
