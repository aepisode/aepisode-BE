package org.sopt.aepisode.global.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest
@ActiveProfiles("prod")
class OpenApiDocsConfigProdTest {

	@Autowired
	MockMvc mockMvc;

	@Test
	void 운영_환경에서는_명세_파일을_볼_수_없다() throws Exception {
		mockMvc.perform(get("/openapi/openapi.yaml")).andExpect(status().isNotFound());
		mockMvc.perform(get("/openapi/paths/star.yaml")).andExpect(status().isNotFound());
	}
}
