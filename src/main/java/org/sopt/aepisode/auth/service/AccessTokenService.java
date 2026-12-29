package org.sopt.aepisode.auth.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class AccessTokenService {

	private final JwtEncoder jwtEncoder;
	private final String issuer;
	private final String audience;
	private final long expirationSeconds;

	public AccessTokenService(
			JwtEncoder jwtEncoder,
			@Value("${jwt.issuer}") String issuer,
			@Value("${jwt.audience}") String audience,
			@Value("${jwt.access-token-expiration-seconds}") long expirationSeconds
	) {
		if (expirationSeconds <= 0) {
			throw new IllegalArgumentException("Access Token 만료 기간은 0초보다 길어야 합니다.");
		}

		this.jwtEncoder = jwtEncoder;
		this.issuer = issuer;
		this.audience = audience;
		this.expirationSeconds = expirationSeconds;
	}

	public String issueAccessToken(Long userId, String sessionId) {
		if (userId == null) {
			throw new IllegalArgumentException("사용자 식별자가 필요합니다.");
		}
		if (!StringUtils.hasText(sessionId)) {
			throw new IllegalArgumentException("세션 식별자가 필요합니다.");
		}

		Instant issuedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer(issuer)
				.audience(List.of(audience))
				.subject(userId.toString())
				.claim("sid", sessionId)
				.issuedAt(issuedAt)
				.expiresAt(issuedAt.plusSeconds(expirationSeconds))
				.build();
		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256)
				.type("at+jwt")
				.build();

		return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
	}
}
