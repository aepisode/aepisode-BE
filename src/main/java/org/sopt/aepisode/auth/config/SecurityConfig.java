package org.sopt.aepisode.auth.config;

import jakarta.servlet.DispatcherType;
import java.util.List;
import java.util.UUID;
import org.sopt.aepisode.auth.exception.SecurityExceptionHandler;
import org.sopt.aepisode.auth.service.AuthSessionService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.transaction.TransactionException;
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
			JwtDecoder jwtDecoder,
			AuthSessionService authSessionService
	) throws Exception {
		JwtAuthenticationConverter jwtAuthenticationConverter = new JwtAuthenticationConverter();
		// 역할·권한 정책이 확정되기 전까지 토큰의 scope를 애플리케이션 권한으로 사용하지 않는다.
		jwtAuthenticationConverter.setJwtGrantedAuthoritiesConverter(jwt -> List.of());
		OrRequestMatcher publicApiRequests = new OrRequestMatcher(
				PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/v1/auth/token/refresh"),
				PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/v1/auth/social/nonce"),
				PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/v1/auth/social/login"),
				PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/v1/auth/logout"),
				PathPatternRequestMatcher.pathPattern(HttpMethod.GET, "/api/v1/terms")
		);
		BearerTokenAuthenticationConverter bearerTokenAuthenticationConverter = new BearerTokenAuthenticationConverter();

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
						.authenticationConverter(request -> publicApiRequests.matches(request)
								? null : bearerTokenAuthenticationConverter.convert(request))
						.jwt(jwt -> jwt
								.decoder(jwtDecoder)
								.jwtAuthenticationConverter(token -> {
									validateSession(token, authSessionService);
									return jwtAuthenticationConverter.convert(token);
								})
						)
				)
				.authorizeHttpRequests(authorize -> authorize
						.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
						.requestMatchers(HttpMethod.GET, PUBLIC_READ_PATHS).permitAll()
						.requestMatchers(HttpMethod.HEAD, PUBLIC_READ_PATHS).permitAll()
						.requestMatchers(publicApiRequests).permitAll()
						.anyRequest().authenticated()
				);

		return http.build();
	}

	private void validateSession(Jwt jwt, AuthSessionService authSessionService) {
		UUID sessionId = UUID.fromString(jwt.getClaimAsString("sid"));
		Long guardianId = Long.valueOf(jwt.getSubject());
		try {
			if (!authSessionService.isActiveSession(sessionId, guardianId)) {
				throw new InvalidBearerTokenException("유효하지 않은 로그인 세션입니다.");
			}
		} catch (DataAccessException | TransactionException exception) {
			// 세션 조회 장애는 토큰 무효와 구분하여 재로그인을 유도하지 않는다.
			throw new OAuth2AuthenticationException(new OAuth2Error(OAuth2ErrorCodes.SERVER_ERROR), exception);
		}
	}
}
