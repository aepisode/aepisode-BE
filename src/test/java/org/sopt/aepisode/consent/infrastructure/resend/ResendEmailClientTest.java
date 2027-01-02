package org.sopt.aepisode.consent.infrastructure.resend;

import org.junit.jupiter.api.Test;
import org.sopt.aepisode.consent.exception.ConsentErrorCode;
import org.sopt.aepisode.consent.exception.GuardianEmailSendException;
import org.sopt.aepisode.consent.exception.GuardianEmailSendException.Outcome;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class ResendEmailClientTest {

    private static final String URL = "https://api.resend.com/emails";
    private static final String IDEMPOTENCY_KEY = "test/guardian-notice/42";

    private final RestTemplate restTemplate = new RestTemplate();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
    private final ResendEmailClient client =
            new ResendEmailClient(restTemplate, "test-key", "notice@example.com");

    @Test
    void 발송이_접수되면_이메일_ID를_반환한다() {
        server.expect(once(), requestTo(URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer test-key"))
                .andExpect(header(HttpHeaders.USER_AGENT, "aepisode-backend/1.0"))
                // 성공 테스트의 헤더 검증
                .andExpect(header("Idempotency-Key", IDEMPOTENCY_KEY))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json("""
                        {
                          "from": "notice@example.com",
                          "to": ["parent@example.com"],
                          "subject": "테스트 제목",
                          "text": "테스트 본문"
                        }
                        """))
                .andRespond(withSuccess("{\"id\":\"email-123\"}", MediaType.APPLICATION_JSON));

        assertThat(sendEmail()).isEqualTo("email-123");
        server.verify();
    }

    @Test
    void 성공_응답에_이메일_ID가_없으면_발송_실패로_처리한다() {
        server.expect(requestTo(URL))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertSendFailed(Outcome.UNKNOWN);
    }

    @Test
    void 발송_요청이_거절되면_발송_실패로_처리한다() {
        server.expect(requestTo(URL))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY));

        assertSendFailed(Outcome.REJECTED);
    }

    @Test
    void 연결이_거부되면_발송_거절로_처리한다() {
        server.expect(requestTo(URL)).andRespond(withException(new ConnectException()));

        assertSendFailed(Outcome.REJECTED);
    }

    @Test
    void 연결_수립_시간이_초과되면_발송_거절로_처리한다() {
        server.expect(requestTo(URL)).andRespond(withException(new HttpConnectTimeoutException("timeout")));

        assertSendFailed(Outcome.REJECTED);
    }

    @Test
    void HTTP_응답_시간이_초과되면_발송_결과를_미확정으로_처리한다() {
        server.expect(requestTo(URL)).andRespond(withException(new HttpTimeoutException("timeout")));

        assertSendFailed(Outcome.UNKNOWN);
    }

    @Test
    void 요청이_충돌하면_발송_결과를_미확정으로_처리한다() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.CONFLICT));

        assertSendFailed(Outcome.UNKNOWN);
    }

    @Test
    void 처리_중인_같은_요청이_있으면_발송_결과를_미확정으로_처리한다() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.CONFLICT)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"statusCode\":409,\"name\":\"concurrent_idempotent_requests\"}"));

        assertSendFailed(Outcome.UNKNOWN);
    }

    @Test
    void 같은_멱등키로_다른_내용을_보내면_내용_불일치로_처리한다() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.CONFLICT)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"statusCode\":409,\"name\":\"invalid_idempotent_request\"}"));

        assertSendFailed(Outcome.CONTENT_MISMATCH);
    }

    @Test
    void 응답_시간이_초과되면_발송_실패_오류를_반환한다() {
        server.expect(requestTo(URL))
                .andRespond(withException(new SocketTimeoutException()));

        assertSendFailed(Outcome.UNKNOWN);
    }

    @Test
    void 멱등키가_비어_있으면_발송을_요청하지_않는다() {
        assertThatThrownBy(() ->
                client.send(" ", "parent@example.com", "테스트 제목", "테스트 본문"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("메일 발송 멱등키가 필요합니다.");

        server.verify();
    }

    @Test
    void 메일_서버가_내부_오류를_반환하면_발송_결과를_미확정으로_처리한다() {
        server.expect(requestTo(URL))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertSendFailed(Outcome.UNKNOWN);
    }

    @Test
    void Resend가_요청_한도_초과를_반환하면_발송_거절로_처리한다() {
        server.expect(requestTo(URL))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertSendFailed(Outcome.REJECTED);
    }

    // 기존 테스트 도우미
    private String sendEmail() {
        return client.send(IDEMPOTENCY_KEY, "parent@example.com", "테스트 제목", "테스트 본문");
    }

    private void assertSendFailed(Outcome expectedOutcome) {
        assertThatThrownBy(this::sendEmail)
                .isInstanceOfSatisfying(GuardianEmailSendException.class, exception -> {
                    assertThat(exception.getErrorCode()).isEqualTo(ConsentErrorCode.EMAIL_SEND_FAILED);
                    assertThat(exception.getOutcome()).isEqualTo(expectedOutcome);
                });
        server.verify();
    }
}
