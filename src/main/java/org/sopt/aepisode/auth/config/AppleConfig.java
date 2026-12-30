package org.sopt.aepisode.auth.config;

import java.time.Duration;
import org.sopt.aepisode.auth.infrastructure.apple.AppleClientSecretGenerator;
import org.sopt.aepisode.auth.infrastructure.apple.AppleIdentityTokenVerifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "auth.apple", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(AppleProperties.class)
public class AppleConfig {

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
}
