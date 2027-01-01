package org.sopt.aepisode.consent.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.consent.dto.request.SendGuardianConsentEmailRequest;
import org.sopt.aepisode.consent.dto.response.SendGuardianConsentEmailResponse;
import org.sopt.aepisode.consent.exception.ConsentErrorCode;
import org.sopt.aepisode.consent.service.GuardianNoticeDispatchService;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.global.response.BaseResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/guardian-consent")
@RequiredArgsConstructor
public class GuardianConsentEmailController {

    private final ObjectProvider<GuardianNoticeDispatchService> dispatchServiceProvider;

    @PostMapping("/email")
    public BaseResponse<SendGuardianConsentEmailResponse> send(
            @Valid @RequestBody SendGuardianConsentEmailRequest request
    ) {
        GuardianNoticeDispatchService service = dispatchServiceProvider.getIfAvailable();
        if (service == null) {
            throw new BusinessException(ConsentErrorCode.EMAIL_SEND_FAILED);
        }

        return BaseResponse.success(service.send(request));
    }
}
