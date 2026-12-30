package org.sopt.aepisode.auth.config;

import java.net.http.HttpClient;
import java.time.Duration;
import org.sopt.aepisode.auth.infrastructure.apple.AppleClientSecretGenerator;
import org.sopt.aepisode.auth.infrastructure.apple.AppleIdentityTokenVerifier;
import org.sopt.aepisode.auth.infrastructure.apple.AppleRefreshTokenCipher;
import org.sopt.aepisode.auth.infrastructure.apple.AppleTokenClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "auth.apple", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(AppleProperties.class)
public class AppleConfig {

	@Bean
	public AppleRefreshTokenCipher appleRefreshTokenCipher(AppleProperties properties) {
		return new AppleRefreshTokenCipher(properties.getRefreshTokenEncryptionKey());
	}

	@Bean
	public AppleClientSecretGenerator appleClientSecretGenerator(AppleProperties properties) {
		return new AppleClientSecretGenerator(
				properties.getClientId(), properties.getTeamId(), properties.getKeyId(), properties.getPrivateKey()
		);
	}

	@Bean
	public AppleIdentityTokenVerifier appleIdentityTokenVerifier(AppleProperties properties) {
		SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
		requestFactory.setConnectTimeout(Duration.ofSeconds(3));
		requestFactory.setReadTimeout(Duration.ofSeconds(5));

		return new AppleIdentityTokenVerifier(properties.getClientId(), new RestTemplate(requestFactory));
	}

	@Bean
	public AppleTokenClient appleTokenClient(
			AppleProperties properties,
			AppleClientSecretGenerator clientSecretGenerator,
			AppleIdentityTokenVerifier identityTokenVerifier
	) {
		// 일회용 인가 코드가 포함된 POST에는 HttpURLConnection의 자동 재전송을 사용하지 않는다.
		HttpClient httpClient = HttpClient.newBuilder()
				.connectTimeout(Duration.ofSeconds(3))
				.followRedirects(HttpClient.Redirect.NEVER)
				.build();
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
		requestFactory.setReadTimeout(Duration.ofSeconds(5));

		return new AppleTokenClient(
				properties.getClientId(), clientSecretGenerator, identityTokenVerifier, new RestTemplate(requestFactory)
		);
	}
}
