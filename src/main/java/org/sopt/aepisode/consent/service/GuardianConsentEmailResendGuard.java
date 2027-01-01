package org.sopt.aepisode.consent.service;

import java.time.OffsetDateTime;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.consent.domain.GuardianNotice;
import org.sopt.aepisode.consent.domain.GuardianNoticeStatus;
import org.sopt.aepisode.consent.exception.ConsentErrorCode;
import org.sopt.aepisode.consent.repository.GuardianNoticeRepository;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class GuardianConsentEmailResendGuard {

    private final GuardianNoticeRepository repository;

    public void checkResendAllowed(Long guardianId, OffsetDateTime now) {
        var lastSentAt = repository
                .findFirstByGuardianIdAndStatusOrderBySentAtDescIdDesc(guardianId, GuardianNoticeStatus.SENT)
                .map(GuardianNotice::getSentAt);

        if (lastSentAt.isPresent() && !GuardianConsentEmailResendPolicy.canResend(lastSentAt.get(), now)) {
            throw new BusinessException(ConsentErrorCode.EMAIL_RESEND_TOO_SOON);
        }
    }
}
