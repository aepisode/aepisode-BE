package org.sopt.aepisode.consent.controller;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.sopt.aepisode.auth.config.SecurityConfig;
import org.sopt.aepisode.auth.service.AuthSessionService;
import org.sopt.aepisode.consent.dto.request.SendGuardianConsentEmailRequest;
import org.sopt.aepisode.consent.dto.response.SendGuardianConsentEmailResponse;
import org.sopt.aepisode.consent.exception.ConsentErrorCode;
import org.sopt.aepisode.consent.service.GuardianNoticeDispatchService;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@WebMvcTest(controllers = GuardianConsentEmailController.class)
@Import(SecurityConfig.class)
@ActiveProfiles("test")
class GuardianConsentEmailControllerTest {

    private static final String PATH = "/api/v1/guardian-consent/email";
    private static final String TOKEN = "test-access-token";
    private static final Long GUARDIAN_ID = 1L;
    private static final UUID SESSION_ID = UUID.fromString("2e121d74-1733-46e9-8c9c-9c10f163ca93");
    private static final String EMAIL = "parent@example.com";
    private static final String VALID_BODY = """
            {"email":"parent@example.com","isLegalGuardian":true}
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private AuthSessionService authSessionService;

    @MockitoBean
    private GuardianNoticeDispatchService dispatchService;

    @Test
    void 인증_없이_요청하면_401을_반환하고_메일을_보내지_않는다() throws Exception {
        mockMvc.perform(post(PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(jsonPath("$.error.code").value("AUTH_401_002"))
                .andExpect(jsonPath("$.error.message").value("토큰이 필요합니다."));

        verifyNoInteractions(dispatchService);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"email\":\"parent@example.com\"}",
            "{\"isLegalGuardian\":true}",
            "{\"email\":\" \",\"isLegalGuardian\":true}"
    })
    void 필수_입력값이_빠지거나_비어_있으면_400을_반환하고_메일을_보내지_않는다(
            String body
    ) throws Exception {
        performAuthenticatedPost(body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(jsonPath("$.error.code").value("COMMON_400_002"))
                .andExpect(jsonPath("$.error.message").value("입력값이 올바르지 않습니다."));

        verifyNoInteractions(dispatchService);
    }

    @Test
    void 발송에_성공하면_발송_시각과_재발송_가능_시각_및_아이_등록_단계를_반환한다() throws Exception {
        var request = new SendGuardianConsentEmailRequest(EMAIL, true);
        var sentAt = OffsetDateTime.parse("2026-12-31T15:00:00+09:00");
        when(dispatchService.send(request))
                .thenReturn(SendGuardianConsentEmailResponse.sent(sentAt, sentAt.plusMinutes(1)));

        performAuthenticatedPost(VALID_BODY)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.sendStatus").value("SENT"))
                .andExpect(jsonPath("$.data.sentAt").value("2026-12-31T15:00:00+09:00"))
                .andExpect(jsonPath("$.data.resendAvailableAt").value("2026-12-31T15:01:00+09:00"))
                .andExpect(jsonPath("$.data.onboardingStep").value("CHILD"))
                .andExpect(jsonPath("$.error").value(nullValue()));

        verify(dispatchService).send(request);
    }

    @Test
    void 재발송_대기_중이면_429와_재발송_제한_코드를_반환한다() throws Exception {
        var request = new SendGuardianConsentEmailRequest(EMAIL, true);
        when(dispatchService.send(request))
                .thenThrow(new BusinessException(ConsentErrorCode.EMAIL_RESEND_TOO_SOON));

        performAuthenticatedPost(VALID_BODY)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(jsonPath("$.error.code").value("CONSENT_429_001"))
                .andExpect(jsonPath("$.error.message").value("잠시 후 다시 보내 주세요."));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "invalid            | true  | INVALID_EMAIL                          | 400 | CONSENT_400_002 | 올바른 이메일 주소를 입력해 주세요.",
            "parent@example.com | false | LEGAL_GUARDIAN_CONFIRMATION_REQUIRED   | 400 | CONSENT_400_003 | 법정대리인 확인이 필요합니다.",
            "parent@example.com | true  | REQUIRED_TERMS_NOT_COMPLETED           | 409 | CONSENT_409_001 | 약관 동의를 먼저 진행해 주세요.",
            "parent@example.com | true  | EMAIL_SEND_FAILED                      | 502 | CONSENT_502_001 | 메일을 보내지 못했습니다."
    })
    void 발송_서비스가_오류를_반환하면_명세의_HTTP_상태와_에러_코드로_응답한다(
            String email, boolean isLegalGuardian, ConsentErrorCode serviceError,
            int expectedStatus, String expectedCode, String expectedMessage
    ) throws Exception {
        var request = new SendGuardianConsentEmailRequest(email, isLegalGuardian);
        when(dispatchService.send(request)).thenThrow(new BusinessException(serviceError));

        String body = """
            {"email":"%s","isLegalGuardian":%s}
            """.formatted(email, isLegalGuardian);

        performAuthenticatedPost(body)
                .andExpect(status().is(expectedStatus))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(jsonPath("$.error.code").value(expectedCode))
                .andExpect(jsonPath("$.error.message").value(expectedMessage))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));

        verify(dispatchService).send(request);
    }

    private ResultActions performAuthenticatedPost(String body) throws Exception {
        Jwt jwt = Jwt.withTokenValue(TOKEN)
                .header("alg", "HS256")
                .subject(GUARDIAN_ID.toString())
                .claim("sid", SESSION_ID.toString())
                .build();

        when(jwtDecoder.decode(TOKEN)).thenReturn(jwt);
        when(authSessionService.isActiveSession(SESSION_ID, GUARDIAN_ID)).thenReturn(true);

        return mockMvc.perform(post(PATH)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }
}
