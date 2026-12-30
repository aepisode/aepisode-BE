package org.sopt.aepisode.auth.dto;

public record SocialLoginResult(
		String accessToken,
		String refreshToken,
		boolean isNewUser
) {
	@Override
	public String toString() {
		return "SocialLoginResult[redacted]";
	}
}
