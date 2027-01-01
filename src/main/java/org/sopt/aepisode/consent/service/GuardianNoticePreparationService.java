package org.sopt.aepisode.consent.service;

import java.time.OffsetDateTime;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.consent.domain.GuardianNotice;
import org.sopt.aepisode.consent.domain.GuardianNoticeStatus;
import org.sopt.aepisode.consent.exception.ConsentErrorCode;
import org.sopt.aepisode.consent.repository.GuardianNoticeRepository;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.guardian.service.GuardianService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GuardianNoticePreparationService {

    private final GuardianService guardianService;
    private final GuardianNoticeRepository noticeRepository;
    private final GuardianConsentEmailResendGuard resendGuard;

    @Transactional
    public Long prepare(Long guardianId, String recipientEmail, OffsetDateTime legalGuardianCheckedAt) {
        // 첫 발송에는 잠글 이력 행이 없으므로 보호자 행을 기준으로 요청을 직렬화한다.
        if (!guardianService.lockActiveGuardian(guardianId)) {
            throw new BusinessException(AuthErrorCode.INVALID_LOGIN);
        }

        if (noticeRepository.existsByGuardianIdAndStatus(guardianId, GuardianNoticeStatus.PENDING)) {
            throw new BusinessException(ConsentErrorCode.EMAIL_RESEND_TOO_SOON);
        }

        // 잠금 대기 시간이 있을 수 있으므로 재발송 가능 여부는 잠금을 얻은 시각에 판단한다.
        resendGuard.checkResendAllowed(guardianId, OffsetDateTime.now());

        GuardianNotice pending = GuardianNotice.pending(guardianId, recipientEmail, legalGuardianCheckedAt);
        return noticeRepository.save(pending).getId();
    }
}
