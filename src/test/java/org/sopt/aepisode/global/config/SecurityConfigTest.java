package org.sopt.aepisode.global.config;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(controllers = SecurityConfigTest.ProbeController.class)
@Import({SecurityConfig.class, SecurityConfigTest.ProbeController.class})
@ActiveProfiles("test")
class SecurityConfigTest {

	@Autowired
	private MockMvc mockMvc;

	@ParameterizedTest
	@ValueSource(strings = {
			"/actuator/health",
			"/swagger-ui.html",
			"/swagger-ui/index.html",
			"/v3/api-docs",
			"/v3/api-docs/swagger-config",
			"/v3/api-docs.yaml"
	})
	void 공개_조회_경로를_요청하면_인증_없이_접근할_수_있다(String path) throws Exception {
		mockMvc.perform(get(path))
				.andExpect(status().isOk())
				.andExpect(result -> assertNull(result.getRequest().getSession(false)));
		mockMvc.perform(head(path)).andExpect(status().isOk());
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"/api/security-probe",
			"/actuator/env",
			"/login",
			"/logout",
			"/error"
	})
	void 보호된_경로를_인증_없이_요청하면_차단된다(String path) throws Exception {
		mockMvc.perform(get(path))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
				.andExpect(header().doesNotExist(HttpHeaders.LOCATION))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data").value(nullValue()))
				.andExpect(jsonPath("$.error.code").value("AUTH_401_000"))
				.andExpect(jsonPath("$.error.message").value("인증이 필요합니다."))
				.andExpect(jsonPath("$.error.errorMessage").value(nullValue()))
				.andExpect(result -> assertNull(result.getRequest().getSession(false)));
	}

	@Test
	void 인증_없이_쓰기_요청을_하면_세션이_생성되지_않고_요청이_차단된다() throws Exception {
		mockMvc.perform(post("/api/security-probe"))
				.andExpect(status().isUnauthorized())
				.andExpect(result -> assertNull(result.getRequest().getSession(false)));
	}

	@Test
	void 공개_조회_경로에_인증_없이_쓰기_요청을_하면_차단된다() throws Exception {
		mockMvc.perform(post("/actuator/health"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void HTTP_Basic_인증_정보로_보호된_경로를_요청하면_차단된다() throws Exception {
		mockMvc.perform(get("/api/security-probe").with(httpBasic("test", "test")))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
	}

	@Test
	void 임의의_Bearer_토큰으로_보호된_경로를_요청하면_차단된다() throws Exception {
		mockMvc.perform(get("/api/security-probe").header(HttpHeaders.AUTHORIZATION, "Bearer test-token"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void 세션에_인증_정보가_있어도_보호된_경로에_접근할_수_없다() throws Exception {
		MockHttpSession session = new MockHttpSession();
		var authentication = UsernamePasswordAuthenticationToken.authenticated(
				"test-user",
				null,
				AuthorityUtils.NO_AUTHORITIES
		);
		session.setAttribute(
				HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
				new SecurityContextImpl(authentication)
		);

		mockMvc.perform(get("/api/security-probe").session(session))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void 인증된_요청은_보호된_경로에_접근하고_다음_미인증_요청은_차단된다() throws Exception {
		mockMvc.perform(get("/api/security-probe").with(user("test-user")))
				.andExpect(status().isOk());
		mockMvc.perform(post("/api/security-probe").with(user("test-user")))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/security-probe"))
				.andExpect(status().isUnauthorized());
	}

	@TestComponent
	@RestController
	static class ProbeController {

		@GetMapping({
				"/api/security-probe",
				"/actuator/health",
				"/actuator/env",
				"/swagger-ui.html",
				"/swagger-ui/index.html",
				"/v3/api-docs",
				"/v3/api-docs/swagger-config",
				"/v3/api-docs.yaml"
		})
		String read() {
			return "ok";
		}

		@PostMapping({"/api/security-probe", "/actuator/health"})
		String write() {
			return "ok";
		}
	}
}
