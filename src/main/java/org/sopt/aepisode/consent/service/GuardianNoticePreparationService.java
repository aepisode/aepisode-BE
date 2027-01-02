package org.sopt.aepisode.consent.service;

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

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class GuardianNoticePreparationService {

    private final GuardianService guardianService;
    private final GuardianNoticeRepository noticeRepository;
    private final GuardianConsentEmailResendGuard resendGuard;

    @Transactional
    public PreparedGuardianNotice prepare(
            Long guardianId, String recipientEmail, OffsetDateTime legalGuardianCheckedAt
    ) {
        // 첫 발송에는 잠글 이력 행이 없으므로 보호자 행을 기준으로 요청을 직렬화한다.
        if (!guardianService.lockActiveGuardian(guardianId)) {
            throw new BusinessException(AuthErrorCode.INVALID_LOGIN);
        }

        Optional<GuardianNotice> unresolved = noticeRepository
                .findFirstByGuardianIdAndStatusOrderByIdDesc(guardianId, GuardianNoticeStatus.PENDING);
        if (unresolved.isPresent()) {
            GuardianNotice notice = unresolved.get();
            LocalDateTime now = LocalDateTime.now();
            if (!GuardianNoticeRecoveryPolicy.canRetry(notice.getUpdatedAt(), now)) {
                throw new BusinessException(ConsentErrorCode.EMAIL_RESEND_TOO_SOON);
            }
            if (notice.getRecipientEmail().equals(recipientEmail)
                    && GuardianNoticeRecoveryPolicy.canReuseKey(notice.getCreatedAt(), now)) {
                noticeRepository.updateLastAttemptedAt(notice.getId(), now);
                return new PreparedGuardianNotice(notice.getId(), true);
            }
            // 이메일이 바뀌었거나 멱등키를 다시 쓸 수 없으면, 결과를 확인하지 못한 채로 닫고 새로 보낸다.
            notice.markUnconfirmed();
        }

        // 잠금 대기 시간이 있을 수 있으므로 재발송 가능 여부는 잠금을 얻은 시각에 판단한다.
        resendGuard.checkResendAllowed(guardianId, OffsetDateTime.now());

        GuardianNotice pending = GuardianNotice.pending(guardianId, recipientEmail, legalGuardianCheckedAt);
        return new PreparedGuardianNotice(noticeRepository.save(pending).getId(), false);
    }
}
