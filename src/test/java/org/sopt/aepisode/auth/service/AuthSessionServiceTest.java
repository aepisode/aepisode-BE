package org.sopt.aepisode.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.sopt.aepisode.auth.domain.AuthSession;
import org.sopt.aepisode.auth.domain.RefreshToken;
import org.sopt.aepisode.auth.domain.RefreshTokenStatus;
import org.sopt.aepisode.auth.domain.SocialCredential;
import org.sopt.aepisode.auth.domain.SocialProvider;
import org.sopt.aepisode.auth.domain.VerifiedSocialLogin;
import org.sopt.aepisode.auth.domain.VerifiedSocialUser;
import org.sopt.aepisode.auth.dto.SocialLoginResult;
import org.sopt.aepisode.auth.dto.TokenPair;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.auth.infrastructure.apple.AppleRefreshTokenCipher;
import org.sopt.aepisode.auth.infrastructure.apple.AppleTokenClient;
import org.sopt.aepisode.auth.repository.AuthSessionRepository;
import org.sopt.aepisode.auth.repository.RefreshTokenRepository;
import org.sopt.aepisode.auth.repository.SocialCredentialRepository;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.global.exception.CommonErrorCode;
import org.sopt.aepisode.guardian.dto.GuardianLoginResult;
import org.sopt.aepisode.guardian.service.GuardianService;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AuthSessionServiceTest {

	private static final Long GUARDIAN_ID = 1L;
	private static final UUID SESSION_ID = UUID.randomUUID();
	private static final long EXPIRATION_SECONDS = 2592000;
	private static final String ACCESS_TOKEN = "test-access-token";
	private static final String NONCE = "A".repeat(43);
	private static final String APPLE_CODE = "test-authorization-code";
	private static final String APPLE_RT = "test-apple-refresh-token";

	@Mock
	private AuthSessionRepository authSessionRepository;

	@Mock
	private RefreshTokenRepository refreshTokenRepository;

	@Mock
	private AccessTokenService accessTokenService;

	@Mock
	private GuardianService guardianService;

	@Mock
	private SocialTokenVerifier googleVerifier;

	@Mock
	private SocialTokenVerifier appleVerifier;

	@Mock
	private NonceService nonceService;

	@Mock
	private SocialCredentialRepository socialCredentialRepository;

	@Mock
	private AppleTokenClient appleTokenClient;

	private final RefreshTokenService refreshTokenService = new RefreshTokenService(EXPIRATION_SECONDS);
	private final AppleRefreshTokenCipher appleRefreshTokenCipher =
			new AppleRefreshTokenCipher(Base64.getEncoder().encodeToString(new byte[32]));

	private AuthSessionService authSessionService;

	@BeforeEach
	void setUp() {
		authSessionService = new AuthSessionService(
				authSessionRepository, refreshTokenRepository, accessTokenService, refreshTokenService, guardianService,
				List.of(googleVerifier, appleVerifier), nonceService, socialCredentialRepository,
				Optional.of(appleRefreshTokenCipher), Optional.of(appleTokenClient)
		);
	}

	@Test
	void 구글_로그인_토큰을_전달하면_일치하는_검증기로_사용자를_검증한다() {
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.GOOGLE, "test-subject");
		when(googleVerifier.provider()).thenReturn(SocialProvider.GOOGLE);
		when(appleVerifier.provider()).thenReturn(SocialProvider.APPLE);
		when(googleVerifier.verify("test-identity-token", NONCE)).thenReturn(user);

		assertThat(authSessionService.verifySocialLogin(SocialProvider.GOOGLE, "test-identity-token", null, NONCE))
				.isEqualTo(new VerifiedSocialLogin(user, NONCE, null));

		InOrder order = inOrder(nonceService, googleVerifier);
		order.verify(nonceService).validateIssuedNonce(SocialProvider.GOOGLE, NONCE);
		order.verify(googleVerifier).verify("test-identity-token", NONCE);
		verify(nonceService, never()).consumeNonce(any(), any());
		verify(appleVerifier, never()).verify(any(), any());
		verifyNoInteractions(appleTokenClient, guardianService, authSessionRepository, refreshTokenRepository, accessTokenService);
	}

	@Test
	void 지원하는_검증기가_없으면_인증을_진행하지_않는다() {
		AuthSessionService service = new AuthSessionService(
				authSessionRepository, refreshTokenRepository, accessTokenService, refreshTokenService, guardianService,
				List.of(), nonceService, socialCredentialRepository, Optional.empty(), Optional.empty()
		);

		assertThatThrownBy(() -> service.verifySocialLogin(SocialProvider.GOOGLE, "test-identity-token", null, NONCE))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT));
		verifyNoInteractions(guardianService, authSessionRepository, refreshTokenRepository, accessTokenService);
	}

	@Test
	void 최초_Apple_Refresh_Token을_암호화하여_인증_정보로_저장한다() {
		String refreshToken = "test-apple-refresh-token";
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.APPLE, "test-subject");
		when(guardianService.findOrRegisterForLogin("APPLE", user.subject(), null))
				.thenReturn(Optional.of(new GuardianLoginResult(GUARDIAN_ID, true)));
		when(socialCredentialRepository.findByGuardianIdAndProvider(GUARDIAN_ID, SocialProvider.APPLE))
				.thenReturn(Optional.empty());
		stubSessionSave();
		when(accessTokenService.issueAccessToken(GUARDIAN_ID, SESSION_ID)).thenReturn(ACCESS_TOKEN);

		authSessionService.login(new VerifiedSocialLogin(user, NONCE, refreshToken));

		ArgumentCaptor<SocialCredential> captor = ArgumentCaptor.forClass(SocialCredential.class);
		verify(socialCredentialRepository).save(captor.capture());
		SocialCredential credential = captor.getValue();
		assertThat(credential.getGuardianId()).isEqualTo(GUARDIAN_ID);
		assertThat(credential.getProvider()).isEqualTo(SocialProvider.APPLE);
		assertThat(credential.getStatus()).isEqualTo("ACTIVE");
		assertThat(credential.getEncryptedRefreshToken()).doesNotContain(refreshToken);
		assertThat(appleRefreshTokenCipher.decrypt(credential.getEncryptedRefreshToken())).isEqualTo(refreshToken);
	}

	@Test
	void 기존_Apple_인증_정보가_있으면_새로운_암호문으로_갱신한다() {
		String previousEncryptedToken = appleRefreshTokenCipher.encrypt("previous-apple-refresh-token");
		SocialCredential credential = SocialCredential.activeApple(GUARDIAN_ID, previousEncryptedToken);
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.APPLE, "test-subject");
		when(guardianService.findOrRegisterForLogin("APPLE", user.subject(), null))
				.thenReturn(Optional.of(new GuardianLoginResult(GUARDIAN_ID, false)));
		when(socialCredentialRepository.findByGuardianIdAndProvider(GUARDIAN_ID, SocialProvider.APPLE))
				.thenReturn(Optional.of(credential));
		stubSessionSave();
		when(accessTokenService.issueAccessToken(GUARDIAN_ID, SESSION_ID)).thenReturn(ACCESS_TOKEN);

		authSessionService.login(new VerifiedSocialLogin(user, NONCE, "new-apple-refresh-token"));

		assertThat(credential.getEncryptedRefreshToken()).isNotEqualTo(previousEncryptedToken);
		assertThat(appleRefreshTokenCipher.decrypt(credential.getEncryptedRefreshToken()))
				.isEqualTo("new-apple-refresh-token");
		verify(socialCredentialRepository, never()).save(any());
	}

	@Test
	void Apple_인증_정보가_활성_상태가_아니면_기존_암호문을_변경하지_않는다() {
		String previousEncryptedToken = appleRefreshTokenCipher.encrypt("previous-apple-refresh-token");
		SocialCredential credential = new SocialCredential(
				GUARDIAN_ID, SocialProvider.APPLE, previousEncryptedToken, "INACTIVE"
		);
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.APPLE, "test-subject");
		when(guardianService.findOrRegisterForLogin("APPLE", user.subject(), null))
				.thenReturn(Optional.of(new GuardianLoginResult(GUARDIAN_ID, false)));
		when(socialCredentialRepository.findByGuardianIdAndProvider(GUARDIAN_ID, SocialProvider.APPLE))
				.thenReturn(Optional.of(credential));

		assertThatThrownBy(() -> authSessionService.login(new VerifiedSocialLogin(user, NONCE, "new-apple-refresh-token")))
				.isInstanceOf(IllegalStateException.class);
		assertThat(credential.getEncryptedRefreshToken()).isEqualTo(previousEncryptedToken);
		verify(socialCredentialRepository, never()).save(any());
		verifyNoInteractions(authSessionRepository, refreshTokenRepository, accessTokenService);
	}

	@Test
	void Apple_Refresh_Token이_비어_있으면_인증_정보를_저장하지_않는다() {
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.APPLE, "test-subject");

		assertThatThrownBy(() -> authSessionService.login(new VerifiedSocialLogin(user, NONCE, " ")))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS));
		verifyNoInteractions(nonceService, guardianService, socialCredentialRepository,
				authSessionRepository, refreshTokenRepository, accessTokenService);
	}

	@Test
	void Apple_RT_암호화_설정이_없으면_인증_정보를_저장하지_않는다() {
		AuthSessionService service = new AuthSessionService(
				authSessionRepository, refreshTokenRepository, accessTokenService, refreshTokenService, guardianService,
				List.of(), nonceService, socialCredentialRepository, Optional.empty(), Optional.empty()
		);
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.APPLE, "test-subject");
		when(guardianService.findOrRegisterForLogin("APPLE", user.subject(), null))
				.thenReturn(Optional.of(new GuardianLoginResult(GUARDIAN_ID, true)));

		assertThatThrownBy(() -> service.login(new VerifiedSocialLogin(user, NONCE, APPLE_RT)))
				.isInstanceOf(IllegalStateException.class);
		verifyNoInteractions(socialCredentialRepository, authSessionRepository, refreshTokenRepository, accessTokenService);
	}

	@Test
	void 동일한_제공자의_검증기가_중복되면_인증을_진행하지_않는다() {
		when(googleVerifier.provider()).thenReturn(SocialProvider.GOOGLE);
		when(appleVerifier.provider()).thenReturn(SocialProvider.GOOGLE);

		assertThatThrownBy(() -> authSessionService.verifySocialLogin(SocialProvider.GOOGLE, "test-identity-token", null, NONCE))
				.isInstanceOf(IllegalStateException.class);
		verify(googleVerifier, never()).verify(any(), any());
		verify(appleVerifier, never()).verify(any(), any());
		verifyNoInteractions(appleTokenClient, guardianService, authSessionRepository, refreshTokenRepository, accessTokenService);
	}

	@Test
	void 발급되지_않았거나_만료된_Nonce이면_소셜_토큰을_검증하지_않는다() {
		when(googleVerifier.provider()).thenReturn(SocialProvider.GOOGLE);
		when(appleVerifier.provider()).thenReturn(SocialProvider.APPLE);
		doThrow(new BusinessException(AuthErrorCode.INVALID_CREDENTIALS))
				.when(nonceService).validateIssuedNonce(SocialProvider.GOOGLE, NONCE);

		assertThatThrownBy(() -> authSessionService.verifySocialLogin(SocialProvider.GOOGLE, "test-identity-token", null, NONCE))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS));
		verify(googleVerifier, never()).verify(any(), any());
		verify(nonceService, never()).consumeNonce(any(), any());
		verifyNoInteractions(guardianService, authSessionRepository, refreshTokenRepository, accessTokenService);
	}

	@Test
	void 소셜_토큰의_Nonce_검증이_실패하면_Nonce를_소비하지_않는다() {
		when(googleVerifier.provider()).thenReturn(SocialProvider.GOOGLE);
		when(appleVerifier.provider()).thenReturn(SocialProvider.APPLE);
		when(googleVerifier.verify("test-identity-token", NONCE))
				.thenThrow(new BusinessException(AuthErrorCode.INVALID_CREDENTIALS));

		assertThatThrownBy(() -> authSessionService.verifySocialLogin(SocialProvider.GOOGLE, "test-identity-token", null, NONCE))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS));
		verify(nonceService).validateIssuedNonce(SocialProvider.GOOGLE, NONCE);
		verify(nonceService, never()).consumeNonce(any(), any());
		verifyNoInteractions(guardianService, authSessionRepository, refreshTokenRepository, accessTokenService);
	}

	@Test
	void 검증된_사용자_정보가_없거나_제공자가_다르면_인증에_실패한다() {
		when(googleVerifier.provider()).thenReturn(SocialProvider.GOOGLE);
		when(appleVerifier.provider()).thenReturn(SocialProvider.APPLE);
		when(googleVerifier.verify("test-identity-token", NONCE))
				.thenReturn(null, new VerifiedSocialUser(SocialProvider.APPLE, "test-subject"));

		for (int attempt = 0; attempt < 2; attempt++) {
			assertThatThrownBy(() -> authSessionService.verifySocialLogin(SocialProvider.GOOGLE, "test-identity-token", null, NONCE))
					.isInstanceOfSatisfying(BusinessException.class,
							exception -> assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS));
		}
		verifyNoInteractions(guardianService, authSessionRepository, refreshTokenRepository, accessTokenService);
	}

	@Test
	void Apple_로그인이_비활성화되어_있으면_인증을_진행하지_않는다() {
		AuthSessionService service = new AuthSessionService(
				authSessionRepository, refreshTokenRepository, accessTokenService, refreshTokenService, guardianService,
				List.of(googleVerifier), nonceService, socialCredentialRepository, Optional.empty(), Optional.empty()
		);

		assertThatThrownBy(() -> service.verifySocialLogin(SocialProvider.APPLE, "test-identity-token", APPLE_CODE, NONCE))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT));
		verifyNoInteractions(googleVerifier, appleVerifier, appleTokenClient, nonceService, guardianService,
				authSessionRepository, refreshTokenRepository, accessTokenService, socialCredentialRepository);
	}

	@Test
	void Apple_인가_코드가_없으면_토큰을_검증하지_않는다() {
		assertThatThrownBy(() -> authSessionService.verifySocialLogin(SocialProvider.APPLE, "test-identity-token", null, NONCE))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT));
		verifyNoInteractions(googleVerifier, appleVerifier, appleTokenClient, nonceService, guardianService);
	}

	@Test
	void Apple_로그인이면_Nonce와_토큰을_검증한_뒤_인가_코드를_교환한다() {
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.APPLE, "test-subject");
		when(googleVerifier.provider()).thenReturn(SocialProvider.GOOGLE);
		when(appleVerifier.provider()).thenReturn(SocialProvider.APPLE);
		when(appleVerifier.verify("test-identity-token", NONCE)).thenReturn(user);
		when(appleTokenClient.exchangeAuthorizationCode(APPLE_CODE, user, NONCE)).thenReturn(APPLE_RT);

		VerifiedSocialLogin result = authSessionService.verifySocialLogin(
				SocialProvider.APPLE, "test-identity-token", APPLE_CODE, NONCE);

		assertThat(result).isEqualTo(new VerifiedSocialLogin(user, NONCE, APPLE_RT));
		assertThat(result.toString()).doesNotContain(APPLE_RT, NONCE, user.subject());
		InOrder order = inOrder(nonceService, appleVerifier, appleTokenClient);
		order.verify(nonceService).validateIssuedNonce(SocialProvider.APPLE, NONCE);
		order.verify(appleVerifier).verify("test-identity-token", NONCE);
		order.verify(appleTokenClient).exchangeAuthorizationCode(APPLE_CODE, user, NONCE);
		verify(nonceService, never()).consumeNonce(any(), any());
		verifyNoInteractions(guardianService, socialCredentialRepository, authSessionRepository, refreshTokenRepository, accessTokenService);
	}

	@Test
	void Apple_Identity_Token이_유효하지_않으면_인가_코드를_교환하지_않는다() {
		when(googleVerifier.provider()).thenReturn(SocialProvider.GOOGLE);
		when(appleVerifier.provider()).thenReturn(SocialProvider.APPLE);
		when(appleVerifier.verify("test-identity-token", NONCE))
				.thenThrow(new BusinessException(AuthErrorCode.INVALID_CREDENTIALS));

		assertThatThrownBy(() -> authSessionService.verifySocialLogin(SocialProvider.APPLE, "test-identity-token", APPLE_CODE, NONCE))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS));
		verifyNoInteractions(appleTokenClient, guardianService, socialCredentialRepository, authSessionRepository);
		verify(nonceService, never()).consumeNonce(any(), any());
	}

	@Test
	void Apple_인가_코드_교환이_실패하면_Nonce를_소비하거나_회원_정보를_저장하지_않는다() {
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.APPLE, "test-subject");
		when(googleVerifier.provider()).thenReturn(SocialProvider.GOOGLE);
		when(appleVerifier.provider()).thenReturn(SocialProvider.APPLE);
		when(appleVerifier.verify("test-identity-token", NONCE)).thenReturn(user);
		when(appleTokenClient.exchangeAuthorizationCode(APPLE_CODE, user, NONCE))
				.thenThrow(new BusinessException(AuthErrorCode.SOCIAL_LOGIN_SERVER_ERROR));

		assertThatThrownBy(() -> authSessionService.verifySocialLogin(SocialProvider.APPLE, "test-identity-token", APPLE_CODE, NONCE))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.SOCIAL_LOGIN_SERVER_ERROR));
		verify(nonceService, never()).consumeNonce(any(), any());
		verifyNoInteractions(guardianService, socialCredentialRepository, authSessionRepository, refreshTokenRepository, accessTokenService);
	}

	@Test
	void Apple_외부_RT가_없으면_자체_토큰을_발급하지_않는다() {
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.APPLE, "test-subject");

		assertThatThrownBy(() -> authSessionService.login(new VerifiedSocialLogin(user, NONCE, null)))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS));
		verifyNoInteractions(nonceService, guardianService, socialCredentialRepository, authSessionRepository, accessTokenService);
	}

	@Test
	void Apple_인가_코드_교환_결과에_RT가_없으면_로그인_서버_오류로_처리한다() {
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.APPLE, "test-subject");
		when(googleVerifier.provider()).thenReturn(SocialProvider.GOOGLE);
		when(appleVerifier.provider()).thenReturn(SocialProvider.APPLE);
		when(appleVerifier.verify("test-identity-token", NONCE)).thenReturn(user);
		when(appleTokenClient.exchangeAuthorizationCode(APPLE_CODE, user, NONCE)).thenReturn(null);

		assertThatThrownBy(() -> authSessionService.verifySocialLogin(
				SocialProvider.APPLE, "test-identity-token", APPLE_CODE, NONCE))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.SOCIAL_LOGIN_SERVER_ERROR));
		verify(nonceService, never()).consumeNonce(any(), any());
		verifyNoInteractions(guardianService, socialCredentialRepository, authSessionRepository, accessTokenService);
	}

	@Test
	void Apple_RT_저장에_실패하면_자체_세션을_발급하지_않는다() {
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.APPLE, "test-subject");
		when(guardianService.findOrRegisterForLogin("APPLE", user.subject(), null))
				.thenReturn(Optional.of(new GuardianLoginResult(GUARDIAN_ID, true)));
		when(socialCredentialRepository.findByGuardianIdAndProvider(GUARDIAN_ID, SocialProvider.APPLE))
				.thenReturn(Optional.empty());
		when(socialCredentialRepository.save(any(SocialCredential.class)))
				.thenThrow(new DataAccessResourceFailureException("저장 실패"));

		assertThatThrownBy(() -> authSessionService.login(new VerifiedSocialLogin(user, NONCE, APPLE_RT)))
				.isInstanceOf(DataAccessResourceFailureException.class);
		verifyNoInteractions(authSessionRepository, refreshTokenRepository, accessTokenService);
	}

	@Test
	void 신규_보호자가_로그인하면_신규_회원_정보와_토큰을_반환한다() {
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.APPLE, "test-subject", "test@example.com");
		when(guardianService.findOrRegisterForLogin("APPLE", user.subject(), user.loginEmail()))
				.thenReturn(Optional.of(new GuardianLoginResult(GUARDIAN_ID, true)));
		when(socialCredentialRepository.findByGuardianIdAndProvider(GUARDIAN_ID, SocialProvider.APPLE))
				.thenReturn(Optional.empty());
		stubSessionSave();
		when(accessTokenService.issueAccessToken(GUARDIAN_ID, SESSION_ID)).thenReturn(ACCESS_TOKEN);

		SocialLoginResult result = authSessionService.login(new VerifiedSocialLogin(user, NONCE, APPLE_RT));

		assertThat(result.isNewUser()).isTrue();
		assertThat(result.accessToken()).isEqualTo(ACCESS_TOKEN);
		assertThat(result.refreshToken()).isNotBlank();
		assertThat(result.toString()).doesNotContain(result.accessToken(), result.refreshToken());
		InOrder order = inOrder(nonceService, guardianService, socialCredentialRepository, authSessionRepository);
		order.verify(nonceService).consumeNonce(SocialProvider.APPLE, NONCE);
		order.verify(guardianService).findOrRegisterForLogin("APPLE", user.subject(), user.loginEmail());
		order.verify(socialCredentialRepository).save(any(SocialCredential.class));
		order.verify(authSessionRepository).saveAndFlush(any(AuthSession.class));
	}

	@Test
	void 기존_보호자가_로그인하면_기존_회원_정보와_토큰을_반환한다() {
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.GOOGLE, "test-subject");
		when(guardianService.findOrRegisterForLogin("GOOGLE", user.subject(), null))
				.thenReturn(Optional.of(new GuardianLoginResult(GUARDIAN_ID, false)));
		stubSessionSave();
		when(accessTokenService.issueAccessToken(GUARDIAN_ID, SESSION_ID)).thenReturn(ACCESS_TOKEN);

		SocialLoginResult result = authSessionService.login(new VerifiedSocialLogin(user, NONCE, null));

		assertThat(result.isNewUser()).isFalse();
		assertThat(result.accessToken()).isEqualTo(ACCESS_TOKEN);
		assertThat(result.refreshToken()).isNotBlank();
		verifyNoInteractions(socialCredentialRepository, appleTokenClient);
	}

	@Test
	void 로그인할_수_없는_보호자이면_세션과_토큰을_발급하지_않는다() {
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.GOOGLE, "test-subject");
		when(guardianService.findOrRegisterForLogin("GOOGLE", user.subject(), null)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> authSessionService.login(new VerifiedSocialLogin(user, NONCE, null)))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS));
		verifyNoInteractions(authSessionRepository, refreshTokenRepository, accessTokenService);
	}

	@Test
	void 검증된_소셜_사용자_정보가_없으면_로그인할_수_없다() {
		assertThatThrownBy(() -> authSessionService.login(null))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS));
		verifyNoInteractions(nonceService, guardianService, authSessionRepository, refreshTokenRepository, accessTokenService);
	}

	@Test
	void Nonce를_소비할_수_없으면_보호자_등록과_토큰_발급을_진행하지_않는다() {
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.GOOGLE, "test-subject");
		doThrow(new BusinessException(AuthErrorCode.INVALID_CREDENTIALS))
				.when(nonceService).consumeNonce(SocialProvider.GOOGLE, NONCE);

		assertThatThrownBy(() -> authSessionService.login(new VerifiedSocialLogin(user, NONCE, null)))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS));
		verifyNoInteractions(guardianService, authSessionRepository, refreshTokenRepository, accessTokenService);
	}

	@Test
	void 로그인_세션을_생성하면_Refresh_Token의_해시를_저장하고_토큰을_발급한다() {
		stubSessionSave();
		when(accessTokenService.issueAccessToken(GUARDIAN_ID, SESSION_ID)).thenReturn(ACCESS_TOKEN);
		Instant before = Instant.now().truncatedTo(ChronoUnit.SECONDS);

		TokenPair tokens = authSessionService.createSession(GUARDIAN_ID);

		Instant after = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		ArgumentCaptor<AuthSession> sessionCaptor = ArgumentCaptor.forClass(AuthSession.class);
		ArgumentCaptor<RefreshToken> tokenCaptor = ArgumentCaptor.forClass(RefreshToken.class);
		InOrder order = inOrder(authSessionRepository, refreshTokenRepository, accessTokenService);
		order.verify(authSessionRepository).saveAndFlush(sessionCaptor.capture());
		order.verify(refreshTokenRepository).saveAndFlush(tokenCaptor.capture());
		order.verify(accessTokenService).issueAccessToken(GUARDIAN_ID, SESSION_ID);
		AuthSession session = sessionCaptor.getValue();
		RefreshToken savedToken = tokenCaptor.getValue();

		assertThat(tokens.accessToken()).isEqualTo(ACCESS_TOKEN);
		assertThat(session.getGuardianId()).isEqualTo(GUARDIAN_ID);
		assertThat(savedToken.getSessionId()).isEqualTo(SESSION_ID);
		assertThat(savedToken.getTokenHash())
				.isEqualTo(refreshTokenService.hashRefreshToken(tokens.refreshToken()))
				.isNotEqualTo(tokens.refreshToken());
		assertThat(savedToken.getStatus()).isEqualTo(RefreshTokenStatus.ACTIVE);
		assertThat(savedToken.getIssuedAt()).isBetween(before, after);
		assertThat(savedToken.getExpiresAt()).isEqualTo(savedToken.getIssuedAt().plusSeconds(EXPIRATION_SECONDS));
		assertThat(session.getExpiresAt()).isEqualTo(savedToken.getExpiresAt());
	}

	@Test
	void 보호자_식별자가_없으면_로그인_세션을_생성할_수_없다() {
		assertThatThrownBy(() -> authSessionService.createSession(null))
				.isInstanceOf(IllegalArgumentException.class);
		verifyNoInteractions(authSessionRepository, refreshTokenRepository, accessTokenService);
	}

	@Test
	void 세션을_저장할_수_없으면_토큰을_발급하지_않는다() {
		when(authSessionRepository.saveAndFlush(any(AuthSession.class)))
				.thenThrow(new DataIntegrityViolationException("세션 저장 실패"));

		assertThatThrownBy(() -> authSessionService.createSession(GUARDIAN_ID))
				.isInstanceOf(DataIntegrityViolationException.class);
		verifyNoInteractions(refreshTokenRepository, accessTokenService);
	}

	@Test
	void Refresh_Token_저장에_실패하면_Access_Token을_발급하지_않는다() {
		stubSessionSave();
		when(refreshTokenRepository.saveAndFlush(any(RefreshToken.class)))
				.thenThrow(new DataIntegrityViolationException("Refresh Token 저장 실패"));

		assertThatThrownBy(() -> authSessionService.createSession(GUARDIAN_ID))
				.isInstanceOf(DataIntegrityViolationException.class);
		verifyNoInteractions(accessTokenService);
	}

	@Test
	void 발급_결과를_문자열로_변환하면_토큰_원문을_노출하지_않는다() {
		TokenPair tokens = new TokenPair(ACCESS_TOKEN, "test-refresh-token");

		assertThat(tokens.toString()).doesNotContain(tokens.accessToken(), tokens.refreshToken());
	}

	@Test
	void 저장된_RT로_로그아웃하면_연결된_세션과_활성_RT를_폐기한다() {
		String refreshToken = refreshTokenService.generateRefreshToken();
		String tokenHash = refreshTokenService.hashRefreshToken(refreshToken);
		Instant now = Instant.now();
		AuthSession session = stubLogoutSession(GUARDIAN_ID);
		RefreshToken token = new RefreshToken(SESSION_ID, tokenHash, now, now.plusSeconds(3600));
		when(refreshTokenRepository.findSessionIdByTokenHash(tokenHash)).thenReturn(Optional.of(SESSION_ID));
		when(refreshTokenRepository.findAllBySessionIdAndStatus(SESSION_ID, RefreshTokenStatus.ACTIVE))
				.thenReturn(List.of(token));

		authSessionService.logout(refreshToken);

		InOrder order = inOrder(authSessionRepository, refreshTokenRepository);
		order.verify(refreshTokenRepository).findSessionIdByTokenHash(tokenHash);
		order.verify(authSessionRepository).findForUpdateById(SESSION_ID);
		order.verify(refreshTokenRepository).findAllBySessionIdAndStatus(SESSION_ID, RefreshTokenStatus.ACTIVE);
		assertThat(session.isActive(Instant.now())).isFalse();
		assertThat(session.getRevokedAt()).isNotNull();
		assertThat(session.getRevokeReason()).isEqualTo("LOGOUT");
		assertThat(token.getStatus()).isEqualTo(RefreshTokenStatus.REVOKED);
		verifyNoInteractions(accessTokenService);
	}

	@Test
	void 만료된_RT라도_저장되어_있으면_연결된_세션을_폐기한다() {
		String refreshToken = refreshTokenService.generateRefreshToken();
		String tokenHash = refreshTokenService.hashRefreshToken(refreshToken);
		Instant now = Instant.now();
		AuthSession session = new AuthSession(GUARDIAN_ID, now.minusSeconds(1));
		RefreshToken token = new RefreshToken(SESSION_ID, tokenHash, now.minusSeconds(3600), now.minusSeconds(1));
		when(refreshTokenRepository.findSessionIdByTokenHash(tokenHash)).thenReturn(Optional.of(SESSION_ID));
		when(authSessionRepository.findForUpdateById(SESSION_ID)).thenReturn(Optional.of(session));
		when(refreshTokenRepository.findAllBySessionIdAndStatus(SESSION_ID, RefreshTokenStatus.ACTIVE))
				.thenReturn(List.of(token));

		authSessionService.logout(refreshToken);

		assertThat(session.isRevoked()).isTrue();
		assertThat(token.getStatus()).isEqualTo(RefreshTokenStatus.REVOKED);
		verifyNoInteractions(accessTokenService);
	}

	@Test
	void RT에_연결된_세션이_존재하지_않으면_로그아웃에_실패한다() {
		String refreshToken = refreshTokenService.generateRefreshToken();
		String tokenHash = refreshTokenService.hashRefreshToken(refreshToken);
		when(refreshTokenRepository.findSessionIdByTokenHash(tokenHash)).thenReturn(Optional.of(SESSION_ID));
		when(authSessionRepository.findForUpdateById(SESSION_ID)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> authSessionService.logout(refreshToken))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_REFRESH_TOKEN));

		InOrder order = inOrder(refreshTokenRepository, authSessionRepository);
		order.verify(refreshTokenRepository).findSessionIdByTokenHash(tokenHash);
		order.verify(authSessionRepository).findForUpdateById(SESSION_ID);
		verifyNoMoreInteractions(authSessionRepository, refreshTokenRepository);
		verifyNoInteractions(accessTokenService);
	}

	@Test
	void 저장되지_않은_RT로_로그아웃하면_세션을_조회하지_않는다() {
		String refreshToken = refreshTokenService.generateRefreshToken();
		String tokenHash = refreshTokenService.hashRefreshToken(refreshToken);
		when(refreshTokenRepository.findSessionIdByTokenHash(tokenHash)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> authSessionService.logout(refreshToken))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_REFRESH_TOKEN));

		verify(refreshTokenRepository).findSessionIdByTokenHash(tokenHash);
		verifyNoMoreInteractions(refreshTokenRepository);
		verifyNoInteractions(authSessionRepository, accessTokenService);
	}

	@Test
	void 형식이_잘못된_RT로_로그아웃하면_세션을_조회하지_않는다() {
		assertThatThrownBy(() -> authSessionService.logout("invalid"))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_REFRESH_TOKEN));

		verifyNoInteractions(authSessionRepository, refreshTokenRepository, accessTokenService);
	}

	@Test
	void 이미_폐기된_세션의_로그아웃_처리를_반복해도_기존_폐기_이력을_유지한다() {
		String refreshToken = refreshTokenService.generateRefreshToken();
		String tokenHash = refreshTokenService.hashRefreshToken(refreshToken);
		AuthSession session = stubLogoutSession(GUARDIAN_ID);
		Instant revokedAt = Instant.now().minusSeconds(10);
		session.revoke(revokedAt, "REUSE_DETECTED");
		when(refreshTokenRepository.findSessionIdByTokenHash(tokenHash)).thenReturn(Optional.of(SESSION_ID));
		when(refreshTokenRepository.findAllBySessionIdAndStatus(SESSION_ID, RefreshTokenStatus.ACTIVE))
				.thenReturn(List.of());

		authSessionService.logout(refreshToken);
		authSessionService.logout(refreshToken);

		assertThat(session.getRevokedAt()).isEqualTo(revokedAt);
		assertThat(session.getRevokeReason()).isEqualTo("REUSE_DETECTED");
	}

	@Test
	void 전체_세션을_무효화하면_모든_미폐기_세션과_활성_RT를_폐기한다() {
		Instant now = Instant.now();
		UUID expiredSessionId = UUID.randomUUID();
		AuthSession activeSession = new AuthSession(GUARDIAN_ID, now.plusSeconds(3600));
		AuthSession expiredSession = new AuthSession(GUARDIAN_ID, now.minusSeconds(1));
		ReflectionTestUtils.setField(activeSession, "id", SESSION_ID);
		ReflectionTestUtils.setField(expiredSession, "id", expiredSessionId);
		RefreshToken activeToken = new RefreshToken(SESSION_ID, "active-hash", now, now.plusSeconds(3600));
		RefreshToken expiredToken = new RefreshToken(expiredSessionId, "expired-hash",
				now.minusSeconds(3600), now.minusSeconds(1));
		List<UUID> sessionIds = List.of(SESSION_ID, expiredSessionId);
		when(authSessionRepository.findAllForUpdateByGuardianIdAndRevokedAtIsNullOrderByIdAsc(GUARDIAN_ID))
				.thenReturn(List.of(activeSession, expiredSession));
		when(refreshTokenRepository.findAllBySessionIdInAndStatus(sessionIds, RefreshTokenStatus.ACTIVE))
				.thenReturn(List.of(activeToken, expiredToken));

		authSessionService.revokeAllSessions(GUARDIAN_ID);

		InOrder order = inOrder(authSessionRepository, refreshTokenRepository);
		order.verify(authSessionRepository).findAllForUpdateByGuardianIdAndRevokedAtIsNullOrderByIdAsc(GUARDIAN_ID);
		order.verify(refreshTokenRepository).findAllBySessionIdInAndStatus(sessionIds, RefreshTokenStatus.ACTIVE);
		assertThat(activeSession.isRevoked()).isTrue();
		assertThat(expiredSession.isRevoked()).isTrue();
		assertThat(activeSession.getRevokedAt()).isEqualTo(expiredSession.getRevokedAt());
		assertThat(activeSession.getRevokeReason()).isEqualTo("ALL_SESSIONS_REVOKED");
		assertThat(expiredSession.getRevokeReason()).isEqualTo("ALL_SESSIONS_REVOKED");
		assertThat(activeToken.getStatus()).isEqualTo(RefreshTokenStatus.REVOKED);
		assertThat(expiredToken.getStatus()).isEqualTo(RefreshTokenStatus.REVOKED);
		verifyNoInteractions(accessTokenService);
	}

	@Test
	void 폐기할_세션이_없으면_RT를_조회하지_않는다() {
		when(authSessionRepository.findAllForUpdateByGuardianIdAndRevokedAtIsNullOrderByIdAsc(GUARDIAN_ID))
				.thenReturn(List.of());

		authSessionService.revokeAllSessions(GUARDIAN_ID);

		verifyNoInteractions(refreshTokenRepository, accessTokenService);
	}

	@Test
	void 보호자_식별자가_없으면_전체_세션을_무효화할_수_없다() {
		assertThatThrownBy(() -> authSessionService.revokeAllSessions(null))
				.isInstanceOf(IllegalArgumentException.class);
		verifyNoInteractions(authSessionRepository, refreshTokenRepository, accessTokenService);
	}

	@Test
	void 전체_세션_무효화_중_RT_조회에_실패하면_세션을_폐기하지_않는다() {
		AuthSession session = new AuthSession(GUARDIAN_ID, Instant.now().plusSeconds(3600));
		ReflectionTestUtils.setField(session, "id", SESSION_ID);
		when(authSessionRepository.findAllForUpdateByGuardianIdAndRevokedAtIsNullOrderByIdAsc(GUARDIAN_ID))
				.thenReturn(List.of(session));
		when(refreshTokenRepository.findAllBySessionIdInAndStatus(List.of(SESSION_ID), RefreshTokenStatus.ACTIVE))
				.thenThrow(new DataAccessResourceFailureException("RT 조회 실패"));

		assertThatThrownBy(() -> authSessionService.revokeAllSessions(GUARDIAN_ID))
				.isInstanceOf(DataAccessResourceFailureException.class);

		assertThat(session.isRevoked()).isFalse();
		verifyNoInteractions(accessTokenService);
	}

	private AuthSession stubLogoutSession(Long guardianId) {
		AuthSession session = new AuthSession(guardianId, Instant.now().plusSeconds(3600));
		ReflectionTestUtils.setField(session, "id", SESSION_ID);
		when(authSessionRepository.findForUpdateById(SESSION_ID)).thenReturn(Optional.of(session));
		return session;
	}

	private void stubSessionSave() {
		when(authSessionRepository.saveAndFlush(any(AuthSession.class))).thenAnswer(invocation -> {
			AuthSession session = invocation.getArgument(0);
			ReflectionTestUtils.setField(session, "id", SESSION_ID);
			return session;
		});
	}
}
