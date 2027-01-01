package org.sopt.aepisode.auth.infrastructure.apple;

import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import javax.net.ssl.SSLException;
import org.sopt.aepisode.auth.domain.SocialProvider;
import org.sopt.aepisode.auth.domain.VerifiedSocialUser;
import org.sopt.aepisode.auth.exception.AppleTokenRevocationException;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestOperations;
import tools.jackson.databind.JsonNode;

public class AppleTokenClient {

	private static final String TOKEN_URI = "https://appleid.apple.com/auth/token";
	private static final String REVOKE_URI = "https://appleid.apple.com/auth/revoke";

	private final String clientId;
	private final AppleClientSecretGenerator clientSecretGenerator;
	private final AppleIdentityTokenVerifier identityTokenVerifier;
	private final RestOperations restOperations;

	public AppleTokenClient(
			String clientId,
			AppleClientSecretGenerator clientSecretGenerator,
			AppleIdentityTokenVerifier identityTokenVerifier,
			RestOperations restOperations
	) {
		this.clientId = clientId;
		this.clientSecretGenerator = clientSecretGenerator;
		this.identityTokenVerifier = identityTokenVerifier;
		this.restOperations = restOperations;
	}

	public String exchangeAuthorizationCode(String authorizationCode, VerifiedSocialUser verifiedUser, String expectedNonce) {
		if (!StringUtils.hasText(authorizationCode) || !StringUtils.hasText(expectedNonce)
				|| verifiedUser == null || verifiedUser.provider() != SocialProvider.APPLE) {
			throw new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
		}

		MultiValueMap<String, String> form = createAuthenticatedForm();
		form.add("code", authorizationCode);
		form.add("grant_type", "authorization_code");

		ResponseEntity<JsonNode> response;
		try {
			// Authorization Code는 일회용이므로 응답이 실패하더라도 같은 코드로 자동 재시도하지 않는다.
			response = restOperations.postForEntity(TOKEN_URI, createFormRequest(form), JsonNode.class);
		} catch (RestClientResponseException exception) {
			throw new BusinessException(isInvalidGrant(exception)
					? AuthErrorCode.INVALID_CREDENTIALS : AuthErrorCode.SOCIAL_LOGIN_SERVER_ERROR);
		} catch (RestClientException exception) {
			throw new BusinessException(AuthErrorCode.SOCIAL_LOGIN_SERVER_ERROR);
		}

		String refreshToken = readText(response.getBody(), "refresh_token");
		String identityToken = readText(response.getBody(), "id_token");
		if (!response.getStatusCode().is2xxSuccessful() || !StringUtils.hasText(refreshToken)
				|| !StringUtils.hasText(identityToken)) {
			throw new BusinessException(AuthErrorCode.SOCIAL_LOGIN_SERVER_ERROR);
		}

		// 인가 코드 교환 결과의 사용자와 최초 Identity Token의 사용자가 달라지면 다른 계정의 RT를 저장하게 된다.
		VerifiedSocialUser exchangedUser = identityTokenVerifier.verify(identityToken, expectedNonce);
		if (exchangedUser == null || exchangedUser.provider() != verifiedUser.provider()
				|| !verifiedUser.subject().equals(exchangedUser.subject())) {
			throw new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
		}
		return refreshToken;
	}

	public void revokeRefreshToken(String refreshToken) {
		if (!StringUtils.hasText(refreshToken)) {
			throw new IllegalArgumentException("Apple Refresh Token이 필요합니다.");
		}

		MultiValueMap<String, String> form = createAuthenticatedForm();
		form.add("token", refreshToken);
		form.add("token_type_hint", "refresh_token");

		ResponseEntity<Void> response;
		try {
			response = restOperations.postForEntity(REVOKE_URI, createFormRequest(form), Void.class);
		} catch (RestClientResponseException exception) {
			throw new AppleTokenRevocationException(isRetryableStatus(exception.getStatusCode()));
		} catch (ResourceAccessException exception) {
			throw new AppleTokenRevocationException(isRetryableNetworkFailure(exception));
		} catch (RestClientException exception) {
			throw new AppleTokenRevocationException(false);
		}

		// Apple은 이미 폐기된 토큰도 200으로 응답한다. 그 외 응답은 폐기 완료로 처리하지 않는다.
		if (response.getStatusCode().value() != HttpStatus.OK.value()) {
			throw new AppleTokenRevocationException(isRetryableStatus(response.getStatusCode()));
		}
	}

	private boolean isRetryableStatus(HttpStatusCode status) {
		return status.value() == HttpStatus.TOO_MANY_REQUESTS.value() || status.is5xxServerError();
	}

	private boolean isRetryableNetworkFailure(ResourceAccessException exception) {
		if (exception.contains(SSLException.class)) {
			return false;
		}

		return exception.contains(SocketTimeoutException.class)
				|| exception.contains(HttpTimeoutException.class)
				|| exception.contains(SocketException.class);
	}

	private MultiValueMap<String, String> createAuthenticatedForm() {
		// RestTemplate의 요청 본문 로그에 인가 코드, 토큰 및 Client Secret이 노출되지 않도록 한다.
		MultiValueMap<String, String> form = new LinkedMultiValueMap<>() {
			@Override
			public String toString() {
				return "AppleTokenRequest[redacted]";
			}
		};
		form.add("client_id", clientId);
		form.add("client_secret", clientSecretGenerator.generate());
		return form;
	}

	private HttpEntity<MultiValueMap<String, String>> createFormRequest(MultiValueMap<String, String> form) {
		HttpHeaders headers = new HttpHeaders();
		headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
		return new HttpEntity<>(form, headers);
	}

	private boolean isInvalidGrant(RestClientResponseException exception) {
		if (exception.getStatusCode().value() != HttpStatus.BAD_REQUEST.value()) {
			return false;
		}
		try {
			return "invalid_grant".equals(readText(exception.getResponseBodyAs(JsonNode.class), "error"));
		} catch (RestClientException | IllegalStateException ignored) {
			return false;
		}
	}

	private String readText(JsonNode response, String fieldName) {
		JsonNode field = response == null ? null : response.get(fieldName);
		return field != null && field.isString() ? field.stringValue() : null;
	}
}
