package org.sopt.aepisode.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
import org.sopt.aepisode.global.entity.BaseTimeEntity;

@Entity
@Table(name = "auth_session")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AuthSession extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(nullable = false, updatable = false)
	private Long guardianId;

	@Column(nullable = false)
	private Instant expiresAt;

	private Instant revokedAt;

	@Column(length = 100)
	private String revokeReason;

	public AuthSession(Long guardianId, Instant expiresAt) {
		this.guardianId = Objects.requireNonNull(guardianId);
		this.expiresAt = Objects.requireNonNull(expiresAt);
	}
}
