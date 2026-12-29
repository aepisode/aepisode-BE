package org.sopt.aepisode.auth.dto;

public record TokenPair(
		String accessToken,
		String refreshToken
) {
	@Override
	public String toString() {
		return "TokenPair[redacted]";
	}
}
