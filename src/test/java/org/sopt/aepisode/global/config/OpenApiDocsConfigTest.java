package org.sopt.aepisode.global.config;

import org.junit.jupiter.api.Test;
import org.sopt.aepisode.auth.config.SecurityConfig;
import org.sopt.aepisode.auth.service.AuthSessionService;
import org.sopt.aepisode.auth.service.AuthenticatedUserService;
import org.sopt.aepisode.auth.service.NonceService;
import org.sopt.aepisode.auth.service.TokenReissueService;
import org.sopt.aepisode.consent.service.GuardianConsentService;
import org.sopt.aepisode.consent.service.TermsConsentService;
import org.sopt.aepisode.script.service.ScriptService;
import org.sopt.aepisode.star.service.StarService;
import org.sopt.aepisode.story.service.StoryProductionService;
import org.sopt.aepisode.story.service.StoryService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest
@Import(SecurityConfig.class)
@ActiveProfiles("dev")
class OpenApiDocsConfigTest {

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private AuthSessionService authSessionService;

    @MockitoBean
    private GuardianConsentService guardianConsentService;

    @MockitoBean
    private TokenReissueService tokenReissueService;

    @MockitoBean
    private NonceService nonceService;

	@MockitoBean
	private TermsConsentService termsConsentService;

	@MockitoBean
	private ScriptService scriptService;

	@MockitoBean
	private StarService starService;

	@MockitoBean
	private StoryService storyService;

	@MockitoBean
	private StoryProductionService storyProductionService;

    @MockitoBean
    private AuthenticatedUserService authenticatedUserService;

    @Test
    void 개발_환경에서는_명세_파일을_볼_수_있다() throws Exception {
        mockMvc.perform(get("/openapi/openapi.yaml")).andExpect(status().isOk());
        mockMvc.perform(get("/openapi/paths/star.yaml")).andExpect(status().isOk());
    }
}
