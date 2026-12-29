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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.sopt.aepisode.global.entity.BaseTimeEntity;

@Entity
@Table(name = "social_credential")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SocialCredential extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false)
	private Long guardianId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 100)
	private SocialProvider provider;

	@Column(nullable = false, columnDefinition = "TEXT")
	private String encryptedRefreshToken;

	@Column(nullable = false, length = 100)
	private String status;

	@Column(nullable = false)
	private int retryCount;

	private Instant nextRetryAt;

	@Column(length = 100)
	private String failureCode;

	private Instant retentionExpiresAt;

	public SocialCredential(Long guardianId, SocialProvider provider, String encryptedRefreshToken, String status) {
		this.guardianId = Objects.requireNonNull(guardianId);
		this.provider = Objects.requireNonNull(provider);
		this.encryptedRefreshToken = Objects.requireNonNull(encryptedRefreshToken);
		this.status = Objects.requireNonNull(status);
	}
}
