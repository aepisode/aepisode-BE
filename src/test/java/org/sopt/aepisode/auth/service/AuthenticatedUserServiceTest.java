package org.sopt.aepisode.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class AuthenticatedUserServiceTest {

	private final AuthenticatedUserService authenticatedUserService = new AuthenticatedUserService();

	@BeforeEach
	@AfterEach
	void clearSecurityContext() {
		SecurityContextHolder.clearContext();
	}

	@ParameterizedTest
	@ValueSource(longs = {123L, 2147483648L, Long.MAX_VALUE, Long.MIN_VALUE})
	void 인증된_JWT가_있으면_토큰의_사용자_식별자를_Long으로_반환한다(long userId) {
		setAuthentication(new JwtAuthenticationToken(createJwt(Long.toString(userId)), List.of(), "other-principal"));

		assertThat(authenticatedUserService.getCurrentUserId()).isEqualTo(userId);
	}

	@Test
	void 인증_정보가_없으면_인증_실패_예외가_발생한다() {
		assertAuthenticationRequired();
	}

	@Test
	void 익명_인증_정보가_있으면_인증_실패_예외가_발생한다() {
		setAuthentication(new AnonymousAuthenticationToken(
				"test-key",
				"anonymousUser",
				AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")
		));

		assertAuthenticationRequired();
	}

	@Test
	void JWT가_아닌_인증_정보가_있으면_인증_실패_예외가_발생한다() {
		setAuthentication(UsernamePasswordAuthenticationToken.authenticated("test-user", null, List.of()));

		assertAuthenticationRequired();
	}

	@Test
	void 인증되지_않은_JWT가_있으면_인증_실패_예외가_발생한다() {
		JwtAuthenticationToken authentication = new JwtAuthenticationToken(createJwt("123"), List.of());
		authentication.setAuthenticated(false);
		setAuthentication(authentication);

		assertAuthenticationRequired();
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {" ", "test-user", "1.5", "9223372036854775808", "-9223372036854775809", "01", "+1", "-0"})
	void JWT에_유효한_사용자_식별자가_없으면_인증_실패_예외가_발생한다(String subject) {
		setAuthentication(new JwtAuthenticationToken(createJwt(subject), List.of(), "other-principal"));

		assertAuthenticationRequired();
	}

	private Jwt createJwt(String subject) {
		Instant now = Instant.now();
		Jwt.Builder builder = Jwt.withTokenValue("test-token")
				.header("alg", "HS256")
				.claim("sid", UUID.randomUUID().toString())
				.issuedAt(now)
				.expiresAt(now.plusSeconds(60));
		if (subject != null) {
			builder.subject(subject);
		}
		return builder.build();
	}

	private void setAuthentication(Authentication authentication) {
		SecurityContext context = SecurityContextHolder.createEmptyContext();
		context.setAuthentication(authentication);
		SecurityContextHolder.setContext(context);
	}

	private void assertAuthenticationRequired() {
		assertThatThrownBy(authenticatedUserService::getCurrentUserId)
				.isInstanceOfSatisfying(BusinessException.class, exception ->
						assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.AUTHENTICATION_REQUIRED)
				);
	}
}
