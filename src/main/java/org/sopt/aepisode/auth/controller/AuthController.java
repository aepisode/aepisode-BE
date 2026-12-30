package org.sopt.aepisode.auth.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.auth.domain.VerifiedSocialLogin;
import org.sopt.aepisode.auth.dto.LogoutRequest;
import org.sopt.aepisode.auth.dto.NonceRequest;
import org.sopt.aepisode.auth.dto.NonceResponse;
import org.sopt.aepisode.auth.dto.SocialLoginRequest;
import org.sopt.aepisode.auth.dto.SocialLoginResult;
import org.sopt.aepisode.auth.dto.TokenPair;
import org.sopt.aepisode.auth.dto.TokenReissueRequest;
import org.sopt.aepisode.auth.service.AuthSessionService;
import org.sopt.aepisode.auth.service.NonceService;
import org.sopt.aepisode.auth.service.TokenReissueService;
import org.sopt.aepisode.global.response.BaseResponse;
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
	private final NonceService nonceService;

	@PostMapping("/social/nonce")
	public BaseResponse<NonceResponse> issueNonce(@Valid @RequestBody NonceRequest request) {
		return BaseResponse.success(new NonceResponse(nonceService.issueNonce(request.provider())));
	}

	@PostMapping("/social/login")
	public BaseResponse<SocialLoginResult> login(@Valid @RequestBody SocialLoginRequest request) {
		VerifiedSocialLogin verifiedLogin = authSessionService.verifySocialLogin(
				request.provider(), request.identityToken(), request.authorizationCode(), request.nonce()
		);
		return BaseResponse.success(authSessionService.login(verifiedLogin));
	}

	@PostMapping("/token/refresh")
	public BaseResponse<TokenPair> reissue(@Valid @RequestBody TokenReissueRequest request) {
		return BaseResponse.success(tokenReissueService.reissue(request.refreshToken(), request.requestId()));
	}

	@PostMapping("/logout")
	public BaseResponse<Void> logout(@Valid @RequestBody LogoutRequest request) {
		authSessionService.logout(request.refreshToken());
		return BaseResponse.success();
	}
}
