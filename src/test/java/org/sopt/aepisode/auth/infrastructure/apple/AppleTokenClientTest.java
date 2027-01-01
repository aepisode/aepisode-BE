package org.sopt.aepisode.auth.infrastructure.apple;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.stream.Stream;
import javax.net.ssl.SSLHandshakeException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.sopt.aepisode.auth.domain.SocialProvider;
import org.sopt.aepisode.auth.domain.VerifiedSocialUser;
import org.sopt.aepisode.auth.exception.AppleTokenRevocationException;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

@ExtendWith(MockitoExtension.class)
class AppleTokenClientTest {

	private static final String TOKEN_URI = "https://appleid.apple.com/auth/token";
	private static final String REVOKE_URI = "https://appleid.apple.com/auth/revoke";
	private static final String CLIENT_ID = "org.sopt.aepisode.test";
	private static final String CLIENT_SECRET = "test-client-secret";
	private static final String AUTHORIZATION_CODE = "test-code+with&special=characters";
	private static final String IDENTITY_TOKEN = "exchanged-identity-token";
	private static final String REFRESH_TOKEN = "test-apple-refresh-token";
	private static final String REFRESH_TOKEN_TO_REVOKE = "test-refresh-token+with&special=characters";
	private static final String NONCE = "A".repeat(43);
	private static final VerifiedSocialUser VERIFIED_USER = new VerifiedSocialUser(
			SocialProvider.APPLE, "apple-user-id", "parent@example.com"
	);

	@Mock
	private AppleClientSecretGenerator clientSecretGenerator;

	@Mock
	private AppleIdentityTokenVerifier identityTokenVerifier;

	private final RestTemplate restTemplate = new RestTemplate();
	private final MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
	private AppleTokenClient tokenClient;

	@BeforeEach
	void setUp() {
		tokenClient = new AppleTokenClient(CLIENT_ID, clientSecretGenerator, identityTokenVerifier, restTemplate);
	}

	@AfterEach
	void verifyRequests() {
		server.verify();
	}

	@Test
	void 인가_코드를_교환하고_같은_사용자로_검증되면_Apple_Refresh_Token을_반환한다() {
		expectExchange(successfulResponse());
		when(identityTokenVerifier.verify(IDENTITY_TOKEN, NONCE))
				.thenReturn(new VerifiedSocialUser(SocialProvider.APPLE, VERIFIED_USER.subject()));

		assertThat(exchange()).isEqualTo(REFRESH_TOKEN);

		verify(clientSecretGenerator).generate();
		verify(identityTokenVerifier).verify(IDENTITY_TOKEN, NONCE);
	}

	@Test
	void 교환된_Identity_Token의_사용자가_다르면_Refresh_Token을_반환하지_않는다() {
		expectExchange(successfulResponse());
		when(identityTokenVerifier.verify(IDENTITY_TOKEN, NONCE))
				.thenReturn(new VerifiedSocialUser(SocialProvider.APPLE, "different-subject", VERIFIED_USER.loginEmail()));

		assertExchangeFailure(AuthErrorCode.INVALID_CREDENTIALS);
	}

	@Test
	void 교환된_Identity_Token의_검증에_실패하면_Refresh_Token을_반환하지_않는다() {
		expectExchange(successfulResponse());
		when(identityTokenVerifier.verify(IDENTITY_TOKEN, NONCE))
				.thenThrow(new BusinessException(AuthErrorCode.INVALID_CREDENTIALS));

		assertExchangeFailure(AuthErrorCode.INVALID_CREDENTIALS);
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {" "})
	void 인가_코드가_비어_있으면_Apple_서버에_요청하지_않는다(String authorizationCode) {
		assertThatThrownBy(() -> tokenClient.exchangeAuthorizationCode(authorizationCode, VERIFIED_USER, NONCE))
				.isInstanceOfSatisfying(BusinessException.class, exception ->
						assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS));
		verifyNoInteractions(clientSecretGenerator, identityTokenVerifier);
	}

	@Test
	void 최초_검증된_사용자가_Apple_사용자가_아니면_토큰을_교환하지_않는다() {
		VerifiedSocialUser googleUser = new VerifiedSocialUser(SocialProvider.GOOGLE, "google-user-id");

		assertThatThrownBy(() -> tokenClient.exchangeAuthorizationCode(AUTHORIZATION_CODE, googleUser, NONCE))
				.isInstanceOfSatisfying(BusinessException.class, exception ->
						assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS));
		verifyNoInteractions(clientSecretGenerator, identityTokenVerifier);
	}

	@Test
	void 최초_검증된_사용자나_Nonce가_없으면_토큰을_교환하지_않는다() {
		assertThatThrownBy(() -> tokenClient.exchangeAuthorizationCode(AUTHORIZATION_CODE, null, NONCE))
				.isInstanceOfSatisfying(BusinessException.class, exception ->
						assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS));
		assertThatThrownBy(() -> tokenClient.exchangeAuthorizationCode(AUTHORIZATION_CODE, VERIFIED_USER, null))
				.isInstanceOfSatisfying(BusinessException.class, exception ->
						assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS));
		verifyNoInteractions(clientSecretGenerator, identityTokenVerifier);
	}

	@Test
	void Apple이_invalid_grant를_반환하면_인증_정보_오류로_처리한다() {
		expectExchange(withBadRequest().body("{\"error\":\"invalid_grant\"}").contentType(MediaType.APPLICATION_JSON));

		assertExchangeFailure(AuthErrorCode.INVALID_CREDENTIALS);
		verifyNoInteractions(identityTokenVerifier);
	}

	@ParameterizedTest
	@ValueSource(strings = {"invalid_client", "invalid_request", "unauthorized_client", "unsupported_grant_type"})
	void Apple이_서버_인증_관련_오류를_반환하면_소셜_로그인_서버_오류로_처리한다(String error) {
		expectExchange(withBadRequest().body("{\"error\":\"" + error + "\"}").contentType(MediaType.APPLICATION_JSON));

		assertExchangeFailure(AuthErrorCode.SOCIAL_LOGIN_SERVER_ERROR);
		verifyNoInteractions(identityTokenVerifier);
	}

	@ParameterizedTest
	@EnumSource(value = HttpStatus.class, names = {"UNAUTHORIZED", "TOO_MANY_REQUESTS", "INTERNAL_SERVER_ERROR", "SERVICE_UNAVAILABLE"})
	void Apple_서버_오류가_발생하면_재시도하지_않고_실패한다(HttpStatus status) {
		expectExchange(withStatus(status));

		assertExchangeFailure(AuthErrorCode.SOCIAL_LOGIN_SERVER_ERROR);
		verifyNoInteractions(identityTokenVerifier);
	}

	@Test
	void Apple_응답_시간을_초과하면_재시도하지_않고_실패한다() {
		expectExchange(withException(new SocketTimeoutException()));

		assertExchangeFailure(AuthErrorCode.SOCIAL_LOGIN_SERVER_ERROR);
		verifyNoInteractions(identityTokenVerifier);
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"{}",
			"{\"id_token\":\"exchanged-identity-token\"}",
			"{\"refresh_token\":\"test-apple-refresh-token\"}",
			"{\"refresh_token\":\" \",\"id_token\":\"exchanged-identity-token\"}",
			"{\"refresh_token\":123,\"id_token\":\"exchanged-identity-token\"}",
			"{\"refresh_token\":\"test-apple-refresh-token\",\"id_token\":123}",
			"invalid-json"
	})
	void Apple_토큰_교환_응답이_유효하지_않으면_소셜_로그인_서버_오류로_처리한다(String body) {
		expectExchange(withSuccess(body, MediaType.APPLICATION_JSON));

		assertExchangeFailure(AuthErrorCode.SOCIAL_LOGIN_SERVER_ERROR);
		verifyNoInteractions(identityTokenVerifier);
	}

	@Test
	void Apple이_빈_성공_응답을_반환하면_소셜_로그인_서버_오류로_처리한다() {
		expectExchange(withSuccess());

		assertExchangeFailure(AuthErrorCode.SOCIAL_LOGIN_SERVER_ERROR);
		verifyNoInteractions(identityTokenVerifier);
	}

	@Test
	void Apple_오류_응답의_형식이_잘못되어도_소셜_로그인_서버_오류로_처리한다() {
		expectExchange(withBadRequest().body("invalid-json").contentType(MediaType.APPLICATION_JSON));

		assertExchangeFailure(AuthErrorCode.SOCIAL_LOGIN_SERVER_ERROR);
		verifyNoInteractions(identityTokenVerifier);
	}

	@Test
	void Apple_Refresh_Token_폐기_요청이_200으로_응답하면_성공한다() {
		expectRevocation(withSuccess());

		tokenClient.revokeRefreshToken(REFRESH_TOKEN_TO_REVOKE);

		verify(clientSecretGenerator).generate();
		verifyNoInteractions(identityTokenVerifier);
	}

	@Test
	void 동일한_Apple_Refresh_Token의_재폐기_요청이_200으로_응답하면_성공한다() {
		expectRevocation(withSuccess());
		expectRevocation(withSuccess());

		tokenClient.revokeRefreshToken(REFRESH_TOKEN_TO_REVOKE);
		tokenClient.revokeRefreshToken(REFRESH_TOKEN_TO_REVOKE);

		verifyNoInteractions(identityTokenVerifier);
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {" "})
	void 폐기할_Apple_Refresh_Token이_비어_있으면_외부_요청을_하지_않는다(String refreshToken) {
		assertThatThrownBy(() -> tokenClient.revokeRefreshToken(refreshToken))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("Apple Refresh Token이 필요합니다.");

		verifyNoInteractions(clientSecretGenerator, identityTokenVerifier);
	}

	@ParameterizedTest
	@ValueSource(strings = {"invalid_client", "invalid_grant", "invalid_request"})
	void Apple이_토큰_폐기_오류를_반환하면_폐기_완료로_처리하지_않는다(String error) {
		expectRevocation(withBadRequest().body("{\"error\":\"" + error + "\"}").contentType(MediaType.APPLICATION_JSON));

		assertRevocationFailure(false);
	}

	@ParameterizedTest
	@EnumSource(value = HttpStatus.class, names = {
			"NO_CONTENT", "TEMPORARY_REDIRECT", "BAD_REQUEST", "UNAUTHORIZED", "FORBIDDEN"
	})
	void Apple_토큰_폐기_응답이_재시도_대상이_아니면_재시도할_수_없는_오류로_처리한다(HttpStatus status) {
		expectRevocation(withStatus(status));

		assertRevocationFailure(false);
	}

	@ParameterizedTest
	@EnumSource(value = HttpStatus.class, names = {
			"TOO_MANY_REQUESTS", "INTERNAL_SERVER_ERROR", "BAD_GATEWAY", "SERVICE_UNAVAILABLE", "GATEWAY_TIMEOUT"
	})
	void Apple_토큰_폐기_요청이_429_또는_5xx로_실패하면_재시도할_수_있는_오류로_처리한다(HttpStatus status) {
		expectRevocation(withStatus(status));

		assertRevocationFailure(true);
	}

	@ParameterizedTest
	@MethodSource("retryableNetworkExceptions")
	void Apple_토큰_폐기_요청에서_일시적_연결_오류가_발생하면_재시도할_수_있는_오류로_처리한다(IOException exception) {
		expectRevocation(withException(exception));

		assertRevocationFailure(true);
	}

	@ParameterizedTest
	@MethodSource("nonRetryableNetworkExceptions")
	void Apple_토큰_폐기_요청에서_재시도_대상이_아닌_연결_오류가_발생하면_재시도할_수_없는_오류로_처리한다(IOException exception) {
		expectRevocation(withException(exception));

		assertRevocationFailure(false);
	}

	@Test
	void Apple_토큰_폐기_요청에서_기타_클라이언트_오류가_발생하면_재시도할_수_없는_오류로_처리한다() {
		expectRevocation(request -> {
			throw new RestClientException("test-client-error");
		});

		assertRevocationFailure(false);
	}

	private static Stream<IOException> retryableNetworkExceptions() {
		return Stream.of(
				new SocketTimeoutException(),
				new HttpTimeoutException("test-timeout"),
				new ConnectException(),
				new SocketException("Connection reset"),
				new IOException("test-io-error", new SocketException("Connection reset"))
		);
	}

	private static Stream<IOException> nonRetryableNetworkExceptions() {
		return Stream.of(
				new SSLHandshakeException("test-certificate-error"),
				new SSLHandshakeException("test-handshake-error", new SocketException("Connection reset")),
				new IOException("test-io-error")
		);
	}

	private String exchange() {
		return tokenClient.exchangeAuthorizationCode(AUTHORIZATION_CODE, VERIFIED_USER, NONCE);
	}

	private void assertExchangeFailure(AuthErrorCode errorCode) {
		assertThatThrownBy(this::exchange).isInstanceOfSatisfying(BusinessException.class, exception -> {
			assertThat(exception.getErrorCode()).isEqualTo(errorCode);
			assertThat(exception.getCause()).isNull();
		});
	}

	private ResponseCreator successfulResponse() {
		return withSuccess("""
				{"access_token":"unused-access-token","token_type":"Bearer","expires_in":3600,
				"refresh_token":"test-apple-refresh-token","id_token":"exchanged-identity-token"}
				""", MediaType.APPLICATION_JSON);
	}

	private void expectExchange(ResponseCreator response) {
		when(clientSecretGenerator.generate()).thenReturn(CLIENT_SECRET);
		MultiValueMap<String, String> expectedForm = new LinkedMultiValueMap<>();
		expectedForm.add("client_id", CLIENT_ID);
		expectedForm.add("client_secret", CLIENT_SECRET);
		expectedForm.add("code", AUTHORIZATION_CODE);
		expectedForm.add("grant_type", "authorization_code");
		server.expect(requestTo(TOKEN_URI))
				.andExpect(method(HttpMethod.POST))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
				.andExpect(content().formData(expectedForm))
				.andRespond(response);
	}

	private void expectRevocation(ResponseCreator response) {
		when(clientSecretGenerator.generate()).thenReturn(CLIENT_SECRET);
		MultiValueMap<String, String> expectedForm = new LinkedMultiValueMap<>();
		expectedForm.add("client_id", CLIENT_ID);
		expectedForm.add("client_secret", CLIENT_SECRET);
		expectedForm.add("token", REFRESH_TOKEN_TO_REVOKE);
		expectedForm.add("token_type_hint", "refresh_token");
		server.expect(requestTo(REVOKE_URI))
				.andExpect(method(HttpMethod.POST))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
				.andExpect(content().formData(expectedForm))
				.andRespond(response);
	}

	private void assertRevocationFailure(boolean retryable) {
		assertThatThrownBy(() -> tokenClient.revokeRefreshToken(REFRESH_TOKEN_TO_REVOKE))
				.isInstanceOfSatisfying(AppleTokenRevocationException.class, exception -> {
					assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.SOCIAL_LOGIN_SERVER_ERROR);
					assertThat(exception.isRetryable()).isEqualTo(retryable);
					assertThat(exception.getCause()).isNull();
				});
		verifyNoInteractions(identityTokenVerifier);
	}
}
