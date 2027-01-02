package org.sopt.aepisode.auth.config;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.core.properties.SwaggerUiConfigProperties;
import org.springdoc.core.properties.SwaggerUiOAuthProperties;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;
import org.springdoc.webmvc.ui.SwaggerConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.security.SecureRandom;
import java.util.Base64;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest
@Import({SecurityConfig.class, JwtConfig.class})
@ImportAutoConfiguration({
        SpringDocConfiguration.class,
        SpringDocConfigProperties.class,
        SpringDocWebMvcConfiguration.class,
        SwaggerConfig.class,
        SwaggerUiConfigProperties.class,
        SwaggerUiOAuthProperties.class
})
@ActiveProfiles("prod")
class SecurityConfigProdTest {

    @Autowired
    private MockMvc mockMvc;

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

    @DynamicPropertySource
    static void registerJwtSecret(DynamicPropertyRegistry registry) {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        String secret = Base64.getEncoder().encodeToString(key);
        registry.add("jwt.secret", () -> secret);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/swagger-ui.html",
            "/swagger-ui/index.html",
            "/v3/api-docs",
            "/v3/api-docs/swagger-config",
            "/v3/api-docs.yaml"
    })
    void 운영_환경에서_Swagger_경로를_요청하면_찾을_수_없다(String path) throws Exception {
        mockMvc.perform(get(path)).andExpect(status().isNotFound());
    }
}
