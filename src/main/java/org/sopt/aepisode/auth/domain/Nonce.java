package org.sopt.aepisode.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "auth_nonce")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Nonce {

	@Id
	@Column(length = 64, updatable = false)
	private String nonceHash;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 100)
	private SocialProvider provider;

	@Column(nullable = false, updatable = false)
	private Instant expiresAt;

	public Nonce(String nonceHash, SocialProvider provider, Instant expiresAt) {
		this.nonceHash = Objects.requireNonNull(nonceHash);
		this.provider = Objects.requireNonNull(provider);
		this.expiresAt = Objects.requireNonNull(expiresAt);
	}
}
