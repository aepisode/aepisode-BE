package org.sopt.aepisode.consent.service;

import org.sopt.aepisode.auth.service.AuthenticatedUserService;
import org.sopt.aepisode.consent.dto.request.SendGuardianConsentEmailRequest;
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
    private final AuthenticatedUserService authenticatedUserService;
    private final GuardianConsentEmailValidator requestValidator;
    private final String subject;
    private final String text;

    public GuardianNoticeDispatchService(
            RequiredTermsConsentReader requiredTermsConsentReader,
            GuardianNoticePreparationService preparationService,
            ResendEmailClient emailClient,
            GuardianNoticeResultService resultService,
            AuthenticatedUserService authenticatedUserService,
            GuardianConsentEmailValidator requestValidator,
            @Value("${consent.resend.namespace}") String namespace,
            @Value("${consent.resend.subject}") String subject,
            @Value("${consent.resend.text}") String text
    ) {
        Assert.hasText(namespace, "Resend 멱등키에 사용할 환경 이름이 필요합니다.");
        Assert.hasText(subject, "보호자 동의 메일 제목이 필요합니다.");
        Assert.hasText(text, "보호자 동의 메일 본문이 필요합니다.");

        this.requiredTermsConsentReader = requiredTermsConsentReader;
        this.preparationService = preparationService;
        this.emailClient = emailClient;
        this.resultService = resultService;
        this.authenticatedUserService = authenticatedUserService;
        this.requestValidator = requestValidator;
        this.namespace = namespace;
        this.subject = subject;
        this.text = text;
    }

    public SendGuardianConsentEmailResponse send(SendGuardianConsentEmailRequest request) {
        Long guardianId = authenticatedUserService.getCurrentUserId();
        requestValidator.validate(request);

        return dispatch(
                guardianId,
                request.email(),
                OffsetDateTime.now(SERVICE_ZONE),
                subject,
                text
        );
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

        PreparedGuardianNotice prepared = preparationService.prepare(guardianId, recipientEmail, checkedAt);
        Long noticeId = prepared.noticeId();
        String idempotencyKey = namespace + "/guardian-notice/" + noticeId;

        try {
            emailClient.send(idempotencyKey, recipientEmail, subject, text);
        } catch (GuardianEmailSendException exception) {
            recordFailure(prepared, exception.getOutcome());
            throw exception;
        }

        OffsetDateTime sentAt = resultService.recordSent(noticeId, OffsetDateTime.now(SERVICE_ZONE));
        return SendGuardianConsentEmailResponse.sent(
                sentAt, GuardianConsentEmailResendPolicy.resendAvailableAt(sentAt));
    }

    private void recordFailure(PreparedGuardianNotice prepared, GuardianEmailSendException.Outcome outcome) {
        switch (outcome) {
            case REJECTED -> {
                // 복구 요청이 거절돼도 첫 발송까지 실패한 것은 아니므로, 결과를 모르는 상태로 둔다.
                if (!prepared.recovery()) {
                    resultService.recordRejected(prepared.noticeId());
                }
            }
            // 메일 문구가 바뀌면 같은 키로는 계속 거절된다. 이력을 닫아 다음 요청은 새로 보내게 한다.
            case CONTENT_MISMATCH -> resultService.recordUnconfirmed(prepared.noticeId());
            case UNKNOWN -> {
                // 결과를 모르므로 PENDING을 유지한다.
            }
        }
    }
}
