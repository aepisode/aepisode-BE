package org.sopt.aepisode.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "refresh_token")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RefreshToken {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(nullable = false, updatable = false)
	private UUID sessionId;

	@Column(nullable = false, updatable = false)
	private String tokenHash;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 100)
	private RefreshTokenStatus status;

	@Column(nullable = false, updatable = false)
	private Instant issuedAt;

	@Column(nullable = false, updatable = false)
	private Instant expiresAt;

	private Instant usedAt;

	private UUID rotationRequestId;

	private Instant reuseDetectedAt;

	private UUID replacedById;

	public RefreshToken(UUID sessionId, String tokenHash, Instant issuedAt, Instant expiresAt) {
		this.sessionId = Objects.requireNonNull(sessionId);
		this.tokenHash = Objects.requireNonNull(tokenHash);
		this.issuedAt = Objects.requireNonNull(issuedAt);
		this.expiresAt = Objects.requireNonNull(expiresAt);
		this.status = RefreshTokenStatus.ACTIVE;
	}
}
