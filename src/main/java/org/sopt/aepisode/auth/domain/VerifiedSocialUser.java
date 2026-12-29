package org.sopt.aepisode.auth.domain;

public record VerifiedSocialUser(
		SocialProvider provider,
		String subject
) {
	public VerifiedSocialUser {
		if (provider == null) {
			throw new IllegalArgumentException("소셜 로그인 제공자가 필요합니다.");
		}
		if (subject == null || subject.isBlank()) {
			throw new IllegalArgumentException("소셜 사용자 식별자가 필요합니다.");
		}
	}
}
