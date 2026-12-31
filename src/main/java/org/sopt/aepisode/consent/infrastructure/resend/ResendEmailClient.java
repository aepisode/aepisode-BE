package org.sopt.aepisode.consent.infrastructure.resend;

import java.util.List;
import org.sopt.aepisode.consent.exception.ConsentErrorCode;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestOperations;

public class ResendEmailClient {

    private static final String SEND_EMAIL_URL = "https://api.resend.com/emails";

    private final RestOperations restOperations;
    private final String apiKey;
    private final String from;

    public ResendEmailClient(RestOperations restOperations, String apiKey, String from) {
        Assert.hasText(apiKey, "Resend API 키가 필요합니다.");
        Assert.hasText(from, "Resend 발신 주소가 필요합니다.");
        this.restOperations = restOperations;
        this.apiKey = apiKey;
        this.from = from;
    }

    public String send(String idempotencyKey, String recipientEmail, String subject, String text) {
        Assert.hasText(idempotencyKey, "메일 발송 멱등키가 필요합니다.");

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(apiKey);
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set(HttpHeaders.USER_AGENT, "aepisode-backend/1.0");
        headers.set("Idempotency-Key", idempotencyKey);

        var body = new SendEmailRequest(from, List.of(recipientEmail), subject, text);
        var request = new HttpEntity<>(body, headers);

        try {
            var response = restOperations.postForEntity(SEND_EMAIL_URL, request, SendEmailResponse.class);
            var result = response.getBody();

            if (!response.getStatusCode().is2xxSuccessful()
                    || result == null || !StringUtils.hasText(result.id())) {
                throw new BusinessException(ConsentErrorCode.EMAIL_SEND_FAILED);
            }

            return result.id();
        } catch (RestClientException exception) {
            throw new BusinessException(ConsentErrorCode.EMAIL_SEND_FAILED);
        }
    }

    private record SendEmailRequest(String from, List<String> to, String subject, String text) {
        @Override
        public String toString() {
            return "SendEmailRequest[redacted]";
        }
    }

    private record SendEmailResponse(String id) {}
}
