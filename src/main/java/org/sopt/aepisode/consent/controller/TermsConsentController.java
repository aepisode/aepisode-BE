package org.sopt.aepisode.consent.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.auth.service.AuthenticatedUserService;
import org.sopt.aepisode.consent.dto.request.SaveConsentsRequest;
import org.sopt.aepisode.consent.dto.response.GetTermsResponse;
import org.sopt.aepisode.consent.dto.response.SaveConsentsResponse;
import org.sopt.aepisode.consent.service.TermsConsentService;
import org.sopt.aepisode.global.response.BaseResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class TermsConsentController {

	private final TermsConsentService termsConsentService;
	private final AuthenticatedUserService authenticatedUserService;

	@GetMapping("/terms")
	public BaseResponse<GetTermsResponse> getTerms() {
		return BaseResponse.success(termsConsentService.getTerms());
	}

	@PostMapping("/consents")
	public BaseResponse<SaveConsentsResponse> saveConsents(@Valid @RequestBody SaveConsentsRequest request) {
		Long guardianId = authenticatedUserService.getCurrentUserId();
		return BaseResponse.success(termsConsentService.saveConsents(guardianId, request.agreements()));
	}
}
