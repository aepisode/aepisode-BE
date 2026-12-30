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

	private static final String ACTIVE_STATUS = "ACTIVE";

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(updatable = false)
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

	public static SocialCredential activeApple(Long guardianId, String encryptedRefreshToken) {
		return new SocialCredential(guardianId, SocialProvider.APPLE, encryptedRefreshToken, ACTIVE_STATUS);
	}

	public void replaceAppleRefreshToken(String encryptedRefreshToken) {
		if (provider != SocialProvider.APPLE || guardianId == null || !ACTIVE_STATUS.equals(status)) {
			throw new IllegalStateException("활성 Apple 인증 정보만 갱신할 수 있습니다.");
		}
		this.encryptedRefreshToken = Objects.requireNonNull(encryptedRefreshToken);
	}
}
