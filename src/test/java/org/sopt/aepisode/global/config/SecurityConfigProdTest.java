package org.sopt.aepisode.global.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest
@Import(SecurityConfig.class)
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
