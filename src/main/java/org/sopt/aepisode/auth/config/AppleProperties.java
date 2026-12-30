package org.sopt.aepisode.auth.config;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Getter
@RequiredArgsConstructor
@Validated
@ConfigurationProperties(prefix = "auth.apple")
public class AppleProperties {

	@NotBlank(message = "APPLE_CLIENT_ID를 설정해야 합니다.")
	private final String clientId;

	@NotBlank(message = "APPLE_TEAM_ID를 설정해야 합니다.")
	private final String teamId;

	@NotBlank(message = "APPLE_KEY_ID를 설정해야 합니다.")
	private final String keyId;

	@NotBlank(message = "APPLE_PRIVATE_KEY를 설정해야 합니다.")
	private final String privateKey;

	@NotBlank(message = "APPLE_REFRESH_TOKEN_ENCRYPTION_KEY를 설정해야 합니다.")
	private final String refreshTokenEncryptionKey;
}
