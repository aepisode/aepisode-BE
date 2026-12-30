package org.sopt.aepisode.auth.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import org.sopt.aepisode.auth.domain.Nonce;
import org.sopt.aepisode.auth.domain.SocialProvider;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.auth.repository.NonceRepository;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NonceService {

	private final NonceRepository nonceRepository;
	private final long expirationSeconds;

	public NonceService(
			NonceRepository nonceRepository,
			@Value("${auth.nonce-expiration-seconds}") long expirationSeconds
	) {
		if (expirationSeconds <= 0) {
			throw new IllegalArgumentException("Nonce 만료 기간은 0초보다 길어야 합니다.");
		}
		this.nonceRepository = nonceRepository;
		this.expirationSeconds = expirationSeconds;
	}

	public String generateNonce() {
		return SecureRandomString.generate();
	}

	public boolean hasValidNonceFormat(String nonce) {
		return SecureRandomString.hasValidFormat(nonce);
	}

	@Transactional
	public String issueNonce(SocialProvider provider) {
		if (provider == null) {
			throw new IllegalArgumentException("소셜 로그인 제공자가 필요합니다.");
		}
		Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
		nonceRepository.deleteExpired(now);
		String nonce = generateNonce();
		nonceRepository.saveAndFlush(new Nonce(hashNonce(nonce), provider, now.plusSeconds(expirationSeconds)));
		return nonce;
	}

	@Transactional(readOnly = true)
	public void validateIssuedNonce(SocialProvider provider, String nonce) {
		String nonceHash = validateAndHash(provider, nonce);
		if (!nonceRepository.existsByNonceHashAndProviderAndExpiresAtAfter(nonceHash, provider, Instant.now())) {
			throw new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
		}
	}

	@Transactional
	public void consumeNonce(SocialProvider provider, String nonce) {
		String nonceHash = validateAndHash(provider, nonce);
		if (nonceRepository.consume(nonceHash, provider, Instant.now()) != 1) {
			throw new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
		}
	}

	private String validateAndHash(SocialProvider provider, String nonce) {
		if (provider == null || !hasValidNonceFormat(nonce)) {
			throw new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
		}
		return hashNonce(nonce);
	}

	private String hashNonce(String nonce) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			return HexFormat.of().formatHex(digest.digest(nonce.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 해시 알고리즘을 사용할 수 없습니다.", exception);
		}
	}
}
