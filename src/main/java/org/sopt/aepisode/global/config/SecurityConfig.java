package org.sopt.aepisode.global.config;

import jakarta.servlet.DispatcherType;
import org.sopt.aepisode.auth.exception.SecurityExceptionHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.json.JsonMapper;

@Configuration
public class SecurityConfig {

	private static final String[] PUBLIC_READ_PATHS = {
			"/actuator/health",
			"/swagger-ui.html",
			"/swagger-ui/**",
			"/v3/api-docs",
			"/v3/api-docs/**",
			"/v3/api-docs.yaml"
	};

	@Bean
	public SecurityExceptionHandler securityExceptionHandler(JsonMapper jsonMapper) {
		return new SecurityExceptionHandler(jsonMapper);
	}

	@Bean
	public SecurityFilterChain securityFilterChain(
			HttpSecurity http,
			SecurityExceptionHandler securityExceptionHandler
	) throws Exception {
		http.sessionManagement(
				session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
				)
				.requestCache(AbstractHttpConfigurer::disable)
				.formLogin(AbstractHttpConfigurer::disable)
				.httpBasic(AbstractHttpConfigurer::disable)
				.logout(AbstractHttpConfigurer::disable)
				// 현재 세션·쿠키 인증을 사용하지 않는다. 로그인·재발급 방식에 따라 CSRF 설정을 재검토한다.
				.csrf(AbstractHttpConfigurer::disable)
				.exceptionHandling(exceptions -> exceptions
						.authenticationEntryPoint(securityExceptionHandler)
						.accessDeniedHandler(securityExceptionHandler)
				)
				.authorizeHttpRequests(authorize -> authorize
						.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
						.requestMatchers(HttpMethod.GET, PUBLIC_READ_PATHS).permitAll()
						.requestMatchers(HttpMethod.HEAD, PUBLIC_READ_PATHS).permitAll()
						.anyRequest().authenticated()
				);

		// 토큰 정책이 확정되기 전에는 JWT 인증을 연결하지 않아 보호 경로의 접근을 차단한다.
		return http.build();
	}
}
