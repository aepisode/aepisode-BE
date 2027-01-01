package org.sopt.aepisode.consent.controller;

import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.consent.dto.response.GetGuardianConsentResponse;
import org.sopt.aepisode.consent.service.GuardianConsentService;
import org.sopt.aepisode.global.response.BaseResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/guardian-consent")
@RequiredArgsConstructor
public class GuardianConsentController {

    private final GuardianConsentService guardianConsentService;

    @GetMapping
    public BaseResponse<GetGuardianConsentResponse> getGuardianConsent() {
        return BaseResponse.success(guardianConsentService.getGuardianConsent());
    }
}
