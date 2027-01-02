package org.sopt.aepisode.consent.service;

import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.consent.domain.GuardianNotice;
import org.sopt.aepisode.consent.domain.GuardianNoticeStatus;
import org.sopt.aepisode.consent.repository.GuardianNoticeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;

@Service
@RequiredArgsConstructor
public class GuardianNoticeResultService {

    private final GuardianNoticeRepository noticeRepository;

    @Transactional
    public OffsetDateTime recordSent(Long noticeId, OffsetDateTime sentAt) {
        GuardianNotice notice = findForUpdate(noticeId);

        // 같은 성공 결과가 다시 들어와도 최초 발송 시각과 재발송 기준을 유지한다.
        if (notice.getStatus() == GuardianNoticeStatus.SENT) {
            return notice.getSentAt();
        }

        notice.markSent(sentAt);
        return notice.getSentAt();
    }

    @Transactional
    public void recordRejected(Long noticeId) {
        GuardianNotice notice = findForUpdate(noticeId);

        if (notice.getStatus() == GuardianNoticeStatus.FAILED) {
            return;
        }

        notice.markFailed();
    }

    @Transactional
    public void recordUnconfirmed(Long noticeId) {
        GuardianNotice notice = findForUpdate(noticeId);
        if (notice.getStatus() == GuardianNoticeStatus.UNCONFIRMED) {
            return;
        }
        notice.markUnconfirmed();
    }

    private GuardianNotice findForUpdate(Long noticeId) {
        return noticeRepository.findForUpdateById(noticeId)
                .orElseThrow(() -> new IllegalStateException("발송 준비 이력을 찾을 수 없습니다."));
    }
}
