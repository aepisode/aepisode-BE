package org.sopt.aepisode.consent.infrastructure.resend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.SocketTimeoutException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.sopt.aepisode.consent.exception.ConsentErrorCode;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

class ResendEmailClientTest {

    private static final String URL = "https://api.resend.com/emails";
    private static final UUID REQUEST_ID = UUID.fromString("957ad928-9faf-4271-963f-1ddba55d119a");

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
                .andExpect(header("Idempotency-Key", REQUEST_ID.toString()))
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

        assertSendFailed();
    }

    @Test
    void 발송_요청이_거절되면_발송_실패로_처리한다() {
        server.expect(requestTo(URL))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY));

        assertSendFailed();
    }

    @Test
    void 응답_시간이_초과되면_발송_실패_오류를_반환한다() {
        server.expect(requestTo(URL))
                .andRespond(withException(new SocketTimeoutException()));

        assertSendFailed();
    }

    private String sendEmail() {
        return client.send(REQUEST_ID, "parent@example.com", "테스트 제목", "테스트 본문");
    }

    private void assertSendFailed() {
        assertThatThrownBy(this::sendEmail)
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(ConsentErrorCode.EMAIL_SEND_FAILED));
        server.verify();
    }
}
