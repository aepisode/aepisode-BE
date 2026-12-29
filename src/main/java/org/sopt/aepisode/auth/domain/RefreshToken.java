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

	public boolean isExpired(Instant now) {
		return !expiresAt.isAfter(now);
	}

	public boolean isActive(Instant now) {
		return status == RefreshTokenStatus.ACTIVE && !now.isBefore(issuedAt) && !isExpired(now);
	}

	public boolean matchesRotationRetry(UUID requestId, Instant now, long retryWindowSeconds) {
		return status == RefreshTokenStatus.USED && requestId != null && requestId.equals(rotationRequestId)
				&& usedAt != null && replacedById != null
				&& !now.isBefore(usedAt) && !now.isAfter(usedAt.plusSeconds(retryWindowSeconds));
	}

	public void markUsed(Instant usedAt, UUID rotationRequestId) {
		Objects.requireNonNull(usedAt);
		Objects.requireNonNull(rotationRequestId);
		if (!isActive(usedAt)) {
			throw new IllegalStateException("사용 가능한 Refresh Token이 아닙니다.");
		}

		this.status = RefreshTokenStatus.USED;
		this.usedAt = usedAt;
		this.rotationRequestId = rotationRequestId;
	}

	public void linkReplacement(UUID replacementId) {
		Objects.requireNonNull(replacementId);
		if (status != RefreshTokenStatus.USED) {
			throw new IllegalStateException("사용된 Refresh Token에만 후속 토큰을 연결할 수 있습니다.");
		}
		if (replacementId.equals(id)) {
			throw new IllegalArgumentException("자기 자신을 후속 토큰으로 연결할 수 없습니다.");
		}

		// 재발급 응답 유실 복구 시 후속 토큰만 교체하고 최초 사용 시각과 요청 ID는 유지한다.
		this.replacedById = replacementId;
	}

	public void revoke() {
		// 사용된 토큰은 재사용 탐지에 필요한 이력을 보존한다.
		if (status == RefreshTokenStatus.ACTIVE) {
			this.status = RefreshTokenStatus.REVOKED;
		}
	}

	public void markReuseDetected(Instant detectedAt) {
		Objects.requireNonNull(detectedAt);
		if (status == RefreshTokenStatus.ACTIVE) {
			throw new IllegalStateException("사용되거나 폐기된 Refresh Token만 재사용을 기록할 수 있습니다.");
		}
		if (reuseDetectedAt == null) {
			this.reuseDetectedAt = detectedAt;
		}
	}
}
