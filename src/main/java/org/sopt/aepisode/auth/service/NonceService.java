package org.sopt.aepisode.auth.service;

import org.springframework.stereotype.Service;

@Service
public class NonceService {

	public String generateNonce() {
		return SecureRandomString.generate();
	}

	public boolean hasValidNonceFormat(String nonce) {
		return SecureRandomString.hasValidFormat(nonce);
	}
}
