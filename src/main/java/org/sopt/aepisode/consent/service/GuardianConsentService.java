package org.sopt.aepisode.consent.service;

import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.auth.service.AuthenticatedUserService;
import org.sopt.aepisode.consent.domain.GuardianNotice;
import org.sopt.aepisode.consent.domain.GuardianNoticeStatus;
import org.sopt.aepisode.consent.dto.response.GetGuardianConsentResponse;
import org.sopt.aepisode.consent.dto.response.GetGuardianConsentResponse.SendStatus;
import org.sopt.aepisode.consent.repository.GuardianNoticeRepository;
import org.sopt.aepisode.guardian.service.GuardianService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

@Service
@RequiredArgsConstructor
public class GuardianConsentService {

    private static final ZoneId SERVICE_ZONE = ZoneId.of("Asia/Seoul");

    private final AuthenticatedUserService authenticatedUserService;
    private final GuardianService guardianService;
    private final GuardianNoticeRepository noticeRepository;

    // 조회 도중 발송 결과가 기록되면 상태와 시각이 어긋날 수 있어, 모든 조회가 같은 시점의 데이터를 보게 한다.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public GetGuardianConsentResponse getGuardianConsent() {
        Long guardianId = authenticatedUserService.getCurrentUserId();
        return noticeRepository.findFirstByGuardianIdOrderByIdDesc(guardianId)
                .map(this::toResponse)
                .orElseGet(() -> new GetGuardianConsentResponse(
                        SendStatus.NONE, guardianService.findLoginEmail(guardianId).orElse(null), null, false, null));
    }

    // 다시 보내기에 실패해도 앞서 성공한 발송과 받은 회신은 유효하므로, 마지막 시도와 따로 조회한다.
    private GetGuardianConsentResponse toResponse(GuardianNotice latestAttempt) {
        Long guardianId = latestAttempt.getGuardianId();
        OffsetDateTime sentAt = noticeRepository
                .findFirstByGuardianIdAndStatusOrderBySentAtDescIdDesc(guardianId, GuardianNoticeStatus.SENT)
                .map(notice -> toServiceTime(notice.getSentAt()))
                .orElse(null);
        OffsetDateTime repliedAt = noticeRepository
                .findFirstByGuardianIdAndRepliedAtIsNotNullOrderByRepliedAtDescIdDesc(guardianId)
                .map(notice -> toServiceTime(notice.getRepliedAt()))
                .orElse(null);
        return new GetGuardianConsentResponse(
                toSendStatus(latestAttempt.getStatus()),
                latestAttempt.getRecipientEmail(),
                sentAt,
                repliedAt != null,
                repliedAt);
    }

    private SendStatus toSendStatus(GuardianNoticeStatus status) {
        return switch (status) {
            case SENT -> SendStatus.SENT;
            // 접수됐는지 모르는 발송은 메일 보내기 API도 실패로 응답하므로 같은 결과를 준다.
            case PENDING, FAILED, UNCONFIRMED -> SendStatus.FAILED;
        };
    }

    private OffsetDateTime toServiceTime(OffsetDateTime time) {
        return time.atZoneSameInstant(SERVICE_ZONE).toOffsetDateTime().truncatedTo(ChronoUnit.SECONDS);
    }
}
