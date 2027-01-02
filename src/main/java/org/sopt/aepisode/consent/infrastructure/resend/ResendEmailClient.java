package org.sopt.aepisode.consent.infrastructure.resend;

import org.sopt.aepisode.consent.exception.GuardianEmailSendException;
import org.sopt.aepisode.consent.exception.GuardianEmailSendException.Outcome;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestOperations;
import org.springframework.web.client.ResourceAccessException;

import java.net.ConnectException;
import java.net.http.HttpConnectTimeoutException;
import java.util.List;

public class ResendEmailClient {

    private static final String SEND_EMAIL_URL = "https://api.resend.com/emails";
    private static final String CONTENT_MISMATCH_ERROR = "invalid_idempotent_request";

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
                throw new GuardianEmailSendException(Outcome.UNKNOWN);
            }

            return result.id();
        } catch (RestClientResponseException exception) {
            Outcome outcome = switch (exception.getStatusCode().value()) {
                case 400, 401, 403, 422, 429 -> Outcome.REJECTED;
                // 처리 중인 요청과 겹쳐도 409라서 오류 이름까지 확인한다.
                case 409 -> exception.getResponseBodyAsString().contains(CONTENT_MISMATCH_ERROR)
                        ? Outcome.CONTENT_MISMATCH : Outcome.UNKNOWN;
                default -> Outcome.UNKNOWN;
            };
            throw new GuardianEmailSendException(outcome);
        } catch (ResourceAccessException exception) {
            // 연결 수립 실패만 거절로 본다. 응답 대기 중 끊겼다면 이미 접수됐을 수 있다.
            boolean connectionFailed = exception.contains(ConnectException.class)
                    || exception.contains(HttpConnectTimeoutException.class);
            throw new GuardianEmailSendException(connectionFailed ? Outcome.REJECTED : Outcome.UNKNOWN);
        } catch (RestClientException exception) {
            throw new GuardianEmailSendException(Outcome.UNKNOWN);
        }
    }

    private record SendEmailRequest(String from, List<String> to, String subject, String text) {
        @Override
        public String toString() {
            return "SendEmailRequest[redacted]";
        }
    }

    private record SendEmailResponse(String id) {
    }
}
