package org.sopt.aepisode.auth.config;

import jakarta.servlet.DispatcherType;
import java.util.List;
import org.sopt.aepisode.auth.exception.SecurityExceptionHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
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
			"/v3/api-docs.yaml",
			"/openapi/**"
	};

	@Bean
	public SecurityExceptionHandler securityExceptionHandler(JsonMapper jsonMapper) {
		return new SecurityExceptionHandler(jsonMapper);
	}

	@Bean
	public SecurityFilterChain securityFilterChain(
			HttpSecurity http,
			SecurityExceptionHandler securityExceptionHandler,
			JwtDecoder jwtDecoder
	) throws Exception {
		JwtAuthenticationConverter jwtAuthenticationConverter = new JwtAuthenticationConverter();
		// 역할·권한 정책이 확정되기 전까지 토큰의 scope를 애플리케이션 권한으로 사용하지 않는다.
		jwtAuthenticationConverter.setJwtGrantedAuthoritiesConverter(jwt -> List.of());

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
				.oauth2ResourceServer(resourceServer -> resourceServer
						.authenticationEntryPoint(securityExceptionHandler)
						.accessDeniedHandler(securityExceptionHandler)
						.jwt(jwt -> jwt
								.decoder(jwtDecoder)
								.jwtAuthenticationConverter(jwtAuthenticationConverter)
						)
				)
				.authorizeHttpRequests(authorize -> authorize
						.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
						.requestMatchers(HttpMethod.GET, PUBLIC_READ_PATHS).permitAll()
						.requestMatchers(HttpMethod.HEAD, PUBLIC_READ_PATHS).permitAll()
						.anyRequest().authenticated()
				);

		// TODO: #62의 세션 무효화 구현 시 인증 과정에 세션 상태 검증을 연결한다.
		return http.build();
	}
}
