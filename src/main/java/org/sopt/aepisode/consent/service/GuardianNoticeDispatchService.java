package org.sopt.aepisode.consent.service;

import org.sopt.aepisode.consent.dto.response.SendGuardianConsentEmailResponse;
import org.sopt.aepisode.consent.exception.ConsentErrorCode;
import org.sopt.aepisode.consent.exception.GuardianEmailSendException;
import org.sopt.aepisode.consent.infrastructure.resend.ResendEmailClient;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.util.Assert;

import java.time.OffsetDateTime;
import java.time.ZoneId;

@Service
@ConditionalOnProperty(prefix = "consent.resend", name = "enabled", havingValue = "true")
public class GuardianNoticeDispatchService {

    private static final ZoneId SERVICE_ZONE = ZoneId.of("Asia/Seoul");

    private final RequiredTermsConsentReader requiredTermsConsentReader;
    private final GuardianNoticePreparationService preparationService;
    private final ResendEmailClient emailClient;
    private final GuardianNoticeResultService resultService;
    private final String namespace;

    public GuardianNoticeDispatchService(
            RequiredTermsConsentReader requiredTermsConsentReader,
            GuardianNoticePreparationService preparationService,
            ResendEmailClient emailClient,
            GuardianNoticeResultService resultService,
            @Value("${consent.resend.namespace}") String namespace
    ) {
        Assert.hasText(namespace, "Resend 멱등키에 사용할 환경 이름이 필요합니다.");
        this.requiredTermsConsentReader = requiredTermsConsentReader;
        this.preparationService = preparationService;
        this.emailClient = emailClient;
        this.resultService = resultService;
        this.namespace = namespace;
    }

    // 호출 전에 인증된 보호자의 필수 약관 동의와 요청값 검증을 완료해야 한다.
    // 준비와 결과 기록은 각각 커밋하고, Resend 호출 중에는 DB 잠금을 유지하지 않는다.
    SendGuardianConsentEmailResponse dispatch(
            Long guardianId, String recipientEmail, OffsetDateTime checkedAt,
            String subject, String text
    ) {
        if (!requiredTermsConsentReader.hasCompletedRequiredTerms(guardianId)) {
            throw new BusinessException(ConsentErrorCode.REQUIRED_TERMS_NOT_COMPLETED);
        }

        Long noticeId = preparationService.prepare(guardianId, recipientEmail, checkedAt);
        String idempotencyKey = namespace + "/guardian-notice/" + noticeId;

        try {
            emailClient.send(idempotencyKey, recipientEmail, subject, text);
        } catch (GuardianEmailSendException exception) {
            if (exception.getOutcome() == GuardianEmailSendException.Outcome.REJECTED) {
                resultService.recordRejected(noticeId);
            }
            throw exception;
        }

        OffsetDateTime sentAt = resultService.recordSent(noticeId, OffsetDateTime.now(SERVICE_ZONE));
        return SendGuardianConsentEmailResponse.sent(
                sentAt, GuardianConsentEmailResendPolicy.resendAvailableAt(sentAt));
    }
}
