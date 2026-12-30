package org.sopt.aepisode.auth.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.GeneralSecurityException;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.sopt.aepisode.auth.domain.SocialProvider;
import org.sopt.aepisode.auth.infrastructure.apple.AppleClientSecretGenerator;
import org.sopt.aepisode.auth.infrastructure.apple.AppleIdentityTokenVerifier;
import org.sopt.aepisode.auth.infrastructure.apple.AppleRefreshTokenCipher;
import org.sopt.aepisode.auth.infrastructure.apple.AppleTokenClient;
import org.sopt.aepisode.auth.service.SocialTokenVerifier;
import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.security.oauth2.jwt.JwtDecoder;

class AppleConfigTest {

	private static String testPrivateKey;

	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
			.withInitializer(context -> {
				MutablePropertySources propertySources = context.getEnvironment().getPropertySources();
				propertySources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
				propertySources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
				new ConfigDataApplicationContextInitializer().initialize(context);
			})
			.withUserConfiguration(AppleConfig.class);

	@BeforeAll
	static void generateTestPrivateKey() throws GeneralSecurityException {
		KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
		generator.initialize(new ECGenParameterSpec("secp256r1"));
		testPrivateKey = "-----BEGIN PRIVATE KEY-----\\n"
				+ Base64.getEncoder().encodeToString(generator.generateKeyPair().getPrivate().getEncoded())
				+ "\\n-----END PRIVATE KEY-----";
	}

	@Test
	void Apple_로그인_설정이_없으면_Apple_로그인이_비활성화된다() {
		contextRunner.run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context).doesNotHaveBean(AppleProperties.class);
			assertThat(context).doesNotHaveBean(AppleIdentityTokenVerifier.class);
			assertThat(context).doesNotHaveBean(SocialTokenVerifier.class);
			assertThat(context).doesNotHaveBean(AppleClientSecretGenerator.class);
			assertThat(context).doesNotHaveBean(AppleTokenClient.class);
			assertThat(context).doesNotHaveBean(AppleRefreshTokenCipher.class);
		});
	}

	@Test
	void Apple_로그인을_비활성화하면_인증_정보가_없어도_컨텍스트가_시작된다() {
		contextRunner.withPropertyValues("APPLE_LOGIN_ENABLED=false")
				.run(context -> {
					assertThat(context).hasNotFailed();
					assertThat(context).doesNotHaveBean(AppleProperties.class);
					assertThat(context).doesNotHaveBean(AppleIdentityTokenVerifier.class);
					assertThat(context).doesNotHaveBean(SocialTokenVerifier.class);
					assertThat(context).doesNotHaveBean(AppleClientSecretGenerator.class);
					assertThat(context).doesNotHaveBean(AppleTokenClient.class);
					assertThat(context).doesNotHaveBean(AppleRefreshTokenCipher.class);
				});
	}

	@Test
	void Apple_로그인을_활성화하고_필수_정보를_설정하면_프로퍼티가_등록된다() {
		withAppleCredentials().run(context -> {
			assertThat(context).hasSingleBean(AppleProperties.class);
			assertThat(context).hasSingleBean(AppleIdentityTokenVerifier.class);
			assertThat(context).hasSingleBean(SocialTokenVerifier.class);
			assertThat(context).hasSingleBean(AppleClientSecretGenerator.class);
			assertThat(context).hasSingleBean(AppleTokenClient.class);
			assertThat(context).hasSingleBean(AppleRefreshTokenCipher.class);
			assertThat(context.getBean(SocialTokenVerifier.class).provider()).isEqualTo(SocialProvider.APPLE);
			AppleProperties properties = context.getBean(AppleProperties.class);
			assertThat(properties.getClientId()).isEqualTo("org.sopt.aepisode.test");
			assertThat(properties.getTeamId()).isEqualTo("test-team-id");
			assertThat(properties.getKeyId()).isEqualTo("test-key-id");
			assertThat(testPrivateKey.equals(properties.getPrivateKey())).isTrue();
		});
	}

	@Test
	void Apple_로그인을_활성화해도_Aepisode_JwtDecoder와_충돌하지_않는다() {
		withAppleCredentials()
				.withPropertyValues("jwt.secret=" + Base64.getEncoder().encodeToString(new byte[32]))
				.withUserConfiguration(JwtConfig.class)
				.run(context -> {
					assertThat(context).hasSingleBean(AppleIdentityTokenVerifier.class);
					assertThat(context).hasSingleBean(JwtDecoder.class);
				});
	}

	@Test
	void Apple_로그인을_활성화하고_잘못된_개인_키를_설정하면_컨텍스트_시작에_실패한다() {
		withAppleCredentials().withPropertyValues("APPLE_PRIVATE_KEY=invalid-key")
				.run(context -> {
					assertThat(context).hasFailed();
					assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(IllegalArgumentException.class)
							.hasStackTraceContaining("APPLE_PRIVATE_KEY");
				});
	}

	@Test
	void Apple_로그인을_활성화하고_잘못된_RT_암호화_키를_설정하면_컨텍스트_시작에_실패한다() {
		withAppleCredentials().withPropertyValues("APPLE_REFRESH_TOKEN_ENCRYPTION_KEY=invalid-key")
				.run(context -> {
					assertThat(context).hasFailed();
					assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(IllegalArgumentException.class)
							.hasStackTraceContaining("APPLE_REFRESH_TOKEN_ENCRYPTION_KEY");
				});
	}

	@Test
	void Apple_로그인을_활성화하고_인증_정보를_설정하지_않으면_컨텍스트_시작에_실패한다() {
		contextRunner.withPropertyValues("APPLE_LOGIN_ENABLED=true")
				.run(context -> {
					assertThat(context).hasFailed();
					assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(BindValidationException.class);
				});
	}

	@ParameterizedTest
	@ValueSource(strings = {"APPLE_CLIENT_ID", "APPLE_TEAM_ID", "APPLE_KEY_ID", "APPLE_PRIVATE_KEY",
			"APPLE_REFRESH_TOKEN_ENCRYPTION_KEY"})
	void Apple_로그인_필수_정보가_공백이면_컨텍스트_시작에_실패한다(String propertyName) {
		withAppleCredentials().withPropertyValues(propertyName + "=")
				.run(context -> {
					assertThat(context).hasFailed();
					assertThat(context.getStartupFailure())
							.hasRootCauseInstanceOf(BindValidationException.class)
							.hasStackTraceContaining(propertyName + "를 설정해야 합니다.");
				});
	}

	private ApplicationContextRunner withAppleCredentials() {
		return contextRunner.withPropertyValues(
				"APPLE_LOGIN_ENABLED=true",
				"APPLE_CLIENT_ID=org.sopt.aepisode.test",
				"APPLE_TEAM_ID=test-team-id",
				"APPLE_KEY_ID=test-key-id",
				"APPLE_PRIVATE_KEY=" + testPrivateKey,
				"APPLE_REFRESH_TOKEN_ENCRYPTION_KEY=" + Base64.getEncoder().encodeToString(new byte[32])
		);
	}
}
