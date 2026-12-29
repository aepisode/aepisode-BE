package org.sopt.aepisode.auth.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class VerifiedSocialUserTest {

	@ParameterizedTest
	@EnumSource(SocialProvider.class)
	void 지원하는_소셜_제공자와_식별자가_있으면_공통_사용자_정보를_생성할_수_있다(SocialProvider provider) {
		VerifiedSocialUser user = new VerifiedSocialUser(provider, "test-subject");

		assertThat(user.provider()).isEqualTo(provider);
		assertThat(user.subject()).isEqualTo("test-subject");
	}

	@Test
	void 소셜_로그인_제공자가_없으면_공통_사용자_정보를_생성할_수_없다() {
		assertThatThrownBy(() -> new VerifiedSocialUser(null, "test-subject"))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {" ", "\t", "\n"})
	void 소셜_사용자_식별자가_없으면_공통_사용자_정보를_생성할_수_없다(String subject) {
		assertThatThrownBy(() -> new VerifiedSocialUser(SocialProvider.APPLE, subject))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void 식별자가_같아도_소셜_제공자가_다르면_서로_다른_사용자로_구분한다() {
		VerifiedSocialUser googleUser = new VerifiedSocialUser(SocialProvider.GOOGLE, "test-subject");
		VerifiedSocialUser appleUser = new VerifiedSocialUser(SocialProvider.APPLE, "test-subject");

		assertThat(googleUser).isNotEqualTo(appleUser);
	}

	@Test
	void 소셜_제공자와_식별자가_모두_같으면_동일한_사용자_정보로_구분한다() {
		VerifiedSocialUser first = new VerifiedSocialUser(SocialProvider.GOOGLE, "test-subject");
		VerifiedSocialUser second = new VerifiedSocialUser(SocialProvider.GOOGLE, "test-subject");

		assertThat(first).isEqualTo(second);
	}

	@ParameterizedTest
	@ValueSource(strings = {"00123", "AbC-123", "apple.user.123"})
	void 소셜_사용자_식별자가_있으면_외부_식별자_원본을_그대로_유지한다(String subject) {
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.APPLE, subject);

		assertThat(user.subject()).isEqualTo(subject);
	}

	@Test
	void 같은_소셜_제공자에서_식별자의_대소문자가_다르면_서로_다른_사용자로_구분한다() {
		VerifiedSocialUser first = new VerifiedSocialUser(SocialProvider.APPLE, "test-subject");
		VerifiedSocialUser second = new VerifiedSocialUser(SocialProvider.APPLE, "Test-subject");

		assertThat(first).isNotEqualTo(second);
	}

	@Test
	void 소셜_사용자_정보에_이메일이_없어도_검증된_사용자_정보를_생성할_수_있다() {
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.APPLE, "test-subject");

		assertThat(user.loginEmail()).isNull();
	}

	@Test
	void 검증된_사용자_정보를_문자열로_변환하면_개인정보를_노출하지_않는다() {
		VerifiedSocialUser user = new VerifiedSocialUser(SocialProvider.APPLE, "test-subject", "test@example.com");

		assertThat(user.loginEmail()).isEqualTo("test@example.com");
		assertThat(user.toString()).doesNotContain(user.subject(), user.loginEmail());
	}
}
