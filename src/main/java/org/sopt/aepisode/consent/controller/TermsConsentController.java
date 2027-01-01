package org.sopt.aepisode.consent.controller;

import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.consent.dto.response.GetTermsResponse;
import org.sopt.aepisode.consent.service.TermsConsentService;
import org.sopt.aepisode.global.response.BaseResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class TermsConsentController {

	private final TermsConsentService termsConsentService;

	@GetMapping("/terms")
	public BaseResponse<GetTermsResponse> getTerms() {
		return BaseResponse.success(termsConsentService.getTerms());
	}
}
