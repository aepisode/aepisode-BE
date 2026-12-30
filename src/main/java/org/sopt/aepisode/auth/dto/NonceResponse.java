package org.sopt.aepisode.auth.dto;

public record NonceResponse(String nonce) {
	@Override
	public String toString() {
		return "NonceResponse[redacted]";
	}
}
