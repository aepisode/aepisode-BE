package org.sopt.aepisode.auth.infrastructure.apple;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.blankOrNullString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.sopt.aepisode.auth.domain.SocialCredential;
import org.sopt.aepisode.auth.domain.SocialProvider;
import org.sopt.aepisode.auth.domain.VerifiedSocialUser;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.auth.repository.SocialCredentialRepository;
import org.sopt.aepisode.auth.service.NonceService;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@SpringBootTest(properties = "auth.apple.enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(AppleLoginIntegrationTest.AppleCipherTestConfig.class)
@Transactional
class AppleLoginIntegrationTest {

	private static final String NONCE_PATH = "/api/v1/auth/social/nonce";
	private static final String LOGIN_PATH = "/api/v1/auth/social/login";
	private static final String FIRST_IDENTITY_TOKEN = "test-first-identity-token";
	private static final String FIRST_CODE = "test-first-authorization-code";
	private static final String FIRST_APPLE_RT = "test-first-apple-refresh-token";
	private static final String SECOND_IDENTITY_TOKEN = "test-second-identity-token";
	private static final String SECOND_CODE = "test-second-authorization-code";
	private static final String SECOND_APPLE_RT = "test-second-apple-refresh-token";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SocialCredentialRepository socialCredentialRepository;

	@Autowired
	private AppleRefreshTokenCipher appleRefreshTokenCipher;

	@Autowired
	private NonceService nonceService;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private EntityManager entityManager;

	@MockitoBean
	private AppleIdentityTokenVerifier appleIdentityTokenVerifier;

	@MockitoBean
	private AppleTokenClient appleTokenClient;

	@BeforeEach
	void setUp() {
		when(appleIdentityTokenVerifier.provider()).thenReturn(SocialProvider.APPLE);
	}

	@Test
	void Apple_로그인에_성공하면_회원과_암호화된_외부_RT를_저장하고_자체_토큰만_응답한다() throws Exception {
		String subject = UUID.randomUUID().toString();
		VerifiedSocialUser firstUser = new VerifiedSocialUser(SocialProvider.APPLE, subject, "parent@example.com");
		VerifiedSocialUser secondUser = new VerifiedSocialUser(SocialProvider.APPLE, subject);
		String firstNonce = issueNonce();
		String secondNonce = issueNonce();
		stubAppleLogin(firstUser, FIRST_IDENTITY_TOKEN, FIRST_CODE, firstNonce, FIRST_APPLE_RT);
		stubAppleLogin(secondUser, SECOND_IDENTITY_TOKEN, SECOND_CODE, secondNonce, SECOND_APPLE_RT);

		String firstResponse = login(FIRST_IDENTITY_TOKEN, FIRST_CODE, firstNonce)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.accessToken").value(not(blankOrNullString())))
				.andExpect(jsonPath("$.data.refreshToken").value(not(blankOrNullString())))
				.andExpect(jsonPath("$.data.isNewUser").value(true))
				.andExpect(jsonPath("$.error").value(nullValue()))
				.andReturn().getResponse().getContentAsString();
		assertThat(firstResponse).doesNotContain(FIRST_APPLE_RT);
		entityManager.flush();
		entityManager.clear();
		Long guardianId = findGuardianId(subject);
		SocialCredential firstCredential = findCredential(guardianId);
		Long credentialId = firstCredential.getId();
		assertThat(appleRefreshTokenCipher.decrypt(firstCredential.getEncryptedRefreshToken())).isEqualTo(FIRST_APPLE_RT);

		String secondResponse = login(SECOND_IDENTITY_TOKEN, SECOND_CODE, secondNonce)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.isNewUser").value(false))
				.andReturn().getResponse().getContentAsString();
		assertThat(secondResponse).doesNotContain(SECOND_APPLE_RT);
		assertThat(JsonPath.<String>read(firstResponse, "$.data.refreshToken"))
				.isNotEqualTo(JsonPath.<String>read(secondResponse, "$.data.refreshToken"));
		entityManager.flush();
		entityManager.clear();

		assertThat(findGuardianId(subject)).isEqualTo(guardianId);
		assertThat(socialCredentialRepository.findAllByGuardianId(guardianId)).hasSize(1);
		SocialCredential updatedCredential = findCredential(guardianId);
		assertThat(updatedCredential.getId()).isEqualTo(credentialId);
		assertThat(updatedCredential.getEncryptedRefreshToken()).doesNotContain(SECOND_APPLE_RT);
		assertThat(appleRefreshTokenCipher.decrypt(updatedCredential.getEncryptedRefreshToken())).isEqualTo(SECOND_APPLE_RT);
		assertThat(jdbc.queryForObject("SELECT login_email FROM guardian WHERE id = ?", String.class, guardianId))
				.isEqualTo("parent@example.com");
	}

	@Test
	void Apple_로그인에_사용한_Nonce를_다시_보내면_인가_코드를_다시_교환하지_않는다() throws Exception {
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.APPLE, UUID.randomUUID().toString());
		String nonce = issueNonce();
		stubAppleLogin(user, FIRST_IDENTITY_TOKEN, FIRST_CODE, nonce, FIRST_APPLE_RT);

		login(FIRST_IDENTITY_TOKEN, FIRST_CODE, nonce).andExpect(status().isOk());
		login(FIRST_IDENTITY_TOKEN, FIRST_CODE, nonce)
				.andExpect(status().isUnauthorized())
				.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
				.andExpect(jsonPath("$.error.code").value("AUTH_401_004"));

		verify(appleIdentityTokenVerifier, times(1)).verify(FIRST_IDENTITY_TOKEN, nonce);
		verify(appleTokenClient, times(1)).exchangeAuthorizationCode(FIRST_CODE, user, nonce);
	}

	@ParameterizedTest
	@EnumSource(value = AuthErrorCode.class, names = {"INVALID_CREDENTIALS", "SOCIAL_LOGIN_SERVER_ERROR"})
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void Apple_인가_코드_교환에_실패하면_가입하지_않고_기존_에러_코드를_반환한다(AuthErrorCode errorCode) throws Exception {
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.APPLE, UUID.randomUUID().toString());
		String nonce = issueNonce();
		when(appleIdentityTokenVerifier.verify(FIRST_IDENTITY_TOKEN, nonce)).thenReturn(user);
		when(appleTokenClient.exchangeAuthorizationCode(FIRST_CODE, user, nonce))
				.thenAnswer(invocation -> {
					assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
					throw new BusinessException(errorCode);
				});

		try {
			ResultActions result = login(FIRST_IDENTITY_TOKEN, FIRST_CODE, nonce)
					.andExpect(status().is(errorCode.getHttpStatus().value()))
					.andExpect(jsonPath("$.success").value(false))
					.andExpect(jsonPath("$.data").value(nullValue()))
					.andExpect(jsonPath("$.error.code").value(errorCode.getCode()))
					.andExpect(jsonPath("$.error.message").value(errorCode.getMessage()))
					.andExpect(jsonPath("$.error.errorMessage").value(nullValue()));
			if (errorCode == AuthErrorCode.INVALID_CREDENTIALS) {
				result.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
			} else {
				result.andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));
			}
			assertThat(jdbc.queryForObject("SELECT count(*) FROM guardian WHERE provider = 'APPLE' AND subject = ?",
					Long.class, user.subject())).isZero();
			nonceService.validateIssuedNonce(SocialProvider.APPLE, nonce);
		} finally {
			byte[] hash = MessageDigest.getInstance("SHA-256").digest(nonce.getBytes(StandardCharsets.UTF_8));
			jdbc.update("DELETE FROM auth_nonce WHERE nonce_hash = ?", HexFormat.of().formatHex(hash));
		}
	}

	private void stubAppleLogin(VerifiedSocialUser user, String identityToken, String code, String nonce, String refreshToken) {
		when(appleIdentityTokenVerifier.verify(identityToken, nonce)).thenReturn(user);
		when(appleTokenClient.exchangeAuthorizationCode(code, user, nonce)).thenReturn(refreshToken);
	}

	private String issueNonce() throws Exception {
		String response = mockMvc.perform(post(NONCE_PATH)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"provider\":\"APPLE\"}"))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		return JsonPath.read(response, "$.data.nonce");
	}

	private ResultActions login(String identityToken, String code, String nonce) throws Exception {
		return mockMvc.perform(post(LOGIN_PATH).contentType(MediaType.APPLICATION_JSON).content("""
				{"provider":"APPLE","identityToken":"%s","authorizationCode":"%s","nonce":"%s"}
				""".formatted(identityToken, code, nonce)));
	}

	private Long findGuardianId(String subject) {
		return jdbc.queryForObject("SELECT id FROM guardian WHERE provider = 'APPLE' AND subject = ?", Long.class, subject);
	}

	private SocialCredential findCredential(Long guardianId) {
		return socialCredentialRepository.findByGuardianIdAndProvider(guardianId, SocialProvider.APPLE).orElseThrow();
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class AppleCipherTestConfig {

		@Bean
		AppleRefreshTokenCipher appleRefreshTokenCipher() {
			return new AppleRefreshTokenCipher(Base64.getEncoder().encodeToString(new byte[32]));
		}
	}
}
