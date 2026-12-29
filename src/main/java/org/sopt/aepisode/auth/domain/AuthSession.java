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

	public boolean isExpired(Instant now) {
		return !expiresAt.isAfter(now);
	}

	public boolean isRevoked() {
		return revokedAt != null;
	}

	public boolean isActive(Instant now) {
		return !isRevoked() && !isExpired(now);
	}

	public void renewExpiration(Instant now, Instant newExpiresAt) {
		Objects.requireNonNull(now);
		Objects.requireNonNull(newExpiresAt);
		if (!isActive(now)) {
			throw new IllegalStateException("유효하지 않은 세션은 만료 시각을 갱신할 수 없습니다.");
		}
		if (!newExpiresAt.isAfter(now)) {
			throw new IllegalArgumentException("새로운 세션 만료 시각은 현재 시각보다 늦어야 합니다.");
		}

		this.expiresAt = newExpiresAt;
	}

	public void revoke(Instant revokedAt, String revokeReason) {
		if (isRevoked()) {
			return;
		}
		Objects.requireNonNull(revokedAt);
		if (revokeReason == null || revokeReason.isBlank()) {
			throw new IllegalArgumentException("세션 폐기 사유가 필요합니다.");
		}

		this.revokedAt = revokedAt;
		this.revokeReason = revokeReason;
	}
}
