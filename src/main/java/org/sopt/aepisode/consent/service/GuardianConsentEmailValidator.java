package org.sopt.aepisode.consent.service;

import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.consent.dto.request.SendGuardianConsentEmailRequest;
import org.sopt.aepisode.consent.exception.ConsentErrorCode;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class GuardianConsentEmailValidator {

    private final Validator validator;

    public void validate(SendGuardianConsentEmailRequest request) {
        if (!validator.validate(request, SendGuardianConsentEmailRequest.EmailFormat.class).isEmpty()) {
            throw new BusinessException(ConsentErrorCode.INVALID_EMAIL);
        }

        if (!Boolean.TRUE.equals(request.isLegalGuardian())) {
            throw new BusinessException(ConsentErrorCode.LEGAL_GUARDIAN_CONFIRMATION_REQUIRED);
        }
    }
}
