package org.sopt.aepisode.consent.controller;

import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;
import org.sopt.aepisode.auth.config.JwtConfig;
import org.sopt.aepisode.auth.config.SecurityConfig;
import org.sopt.aepisode.auth.service.AuthSessionService;
import org.sopt.aepisode.consent.dto.response.GetGuardianConsentResponse;
import org.sopt.aepisode.consent.dto.response.GetGuardianConsentResponse.SendStatus;
import org.sopt.aepisode.consent.service.GuardianConsentService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = GuardianConsentController.class)
@Import({SecurityConfig.class, JwtConfig.class})
@ActiveProfiles("test")
class GuardianConsentControllerTest {

    private static final String PATH = "/api/v1/guardian-consent";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private GuardianConsentService guardianConsentService;

    @MockitoBean
    private AuthSessionService authSessionService;

    @Test
    void 회신까지_받았으면_발송과_회신_상태를_명세의_형식으로_반환한다() throws Exception {
        when(guardianConsentService.getGuardianConsent()).thenReturn(new GetGuardianConsentResponse(
                SendStatus.SENT, "parent@example.com",
                OffsetDateTime.parse("2026-12-31T15:00:00+09:00"), true,
                OffsetDateTime.parse("2027-01-01T01:30:00+09:00")));

        mockMvc.perform(get(PATH).with(jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.error").value(nullValue()))
                .andExpect(jsonPath("$.data.sendStatus").value("SENT"))
                .andExpect(jsonPath("$.data.email").value("parent@example.com"))
                .andExpect(jsonPath("$.data.sentAt").value("2026-12-31T15:00:00+09:00"))
                .andExpect(jsonPath("$.data.replied").value(true))
                .andExpect(jsonPath("$.data.repliedAt").value("2027-01-01T01:30:00+09:00"));
    }

    @Test
    void 값이_없는_항목도_빼지_않고_null로_반환한다() throws Exception {
        when(guardianConsentService.getGuardianConsent())
                .thenReturn(new GetGuardianConsentResponse(SendStatus.NONE, null, null, false, null));

        mockMvc.perform(get(PATH).with(jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sendStatus").value("NONE"))
                .andExpect(jsonPath("$.data.replied").value(false))
                .andExpect(jsonPath("$.data", hasKey("email")))
                .andExpect(jsonPath("$.data.email").value(nullValue()))
                .andExpect(jsonPath("$.data", hasKey("sentAt")))
                .andExpect(jsonPath("$.data.sentAt").value(nullValue()))
                .andExpect(jsonPath("$.data", hasKey("repliedAt")))
                .andExpect(jsonPath("$.data.repliedAt").value(nullValue()));
    }

    @Test
    void 인증_없이_요청하면_조회하지_않고_401을_반환한다() throws Exception {
        mockMvc.perform(get(PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("AUTH_401_002"));
        verifyNoInteractions(guardianConsentService);
    }
}
