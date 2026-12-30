package org.sopt.aepisode.auth.domain;

public record VerifiedSocialLogin(
		VerifiedSocialUser user,
		String nonce,
		String providerRefreshToken
) {
	@Override
	public String toString() {
		return "VerifiedSocialLogin[redacted]";
	}
}
