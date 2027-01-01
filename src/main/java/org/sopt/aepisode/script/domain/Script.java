package org.sopt.aepisode.script.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.sopt.aepisode.global.entity.BaseTimeEntity;

@Entity
@Table(name = "script")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Script extends BaseTimeEntity {

	private static final Duration RETENTION = Duration.ofDays(7);

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false)
	private Long guardianId;

	@Column(nullable = false, updatable = false, length = 100)
	private String requestKey;

	@Column(name = "concern", nullable = false, updatable = false, columnDefinition = "TEXT")
	private String worry;

	@Column(columnDefinition = "TEXT")
	private String title;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(columnDefinition = "jsonb")
	private ScriptContent content;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 100)
	private ScriptStatus status;

	@Enumerated(EnumType.STRING)
	@Column(name = "failure_reason", columnDefinition = "TEXT")
	private ScriptFailReason failReason;

	@Column(name = "is_edited", nullable = false)
	private boolean edited;

	@Column(nullable = false)
	private boolean rewriteUsed;

	private Instant startedAt;

	private Instant completedAt;

	private Instant expiresAt;

	public Script(Long guardianId, String requestKey, String worry) {
		this.guardianId = guardianId;
		this.requestKey = requestKey;
		this.worry = worry;
		this.status = ScriptStatus.GENERATING;
	}

	public boolean isGenerating() {
		return status == ScriptStatus.GENERATING;
	}

	public boolean isExpired() {
		return expiresAt != null && !expiresAt.isAfter(Instant.now());
	}

	public boolean isRegenerable() {
		return status == ScriptStatus.READY && !rewriteUsed;
	}

	public void start() {
		this.startedAt = Instant.now();
	}

	public void complete(ScriptContent content) {
		this.content = content;
		this.title = content.title();
		this.status = ScriptStatus.READY;
		// DB는 마이크로초까지만 저장한다. 먼저 잘라야 만료일이 완성 시각에서 정확히 7일 뒤가 된다.
		this.completedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
		this.expiresAt = completedAt.plus(RETENTION);
	}

	public void fail(ScriptFailReason failReason) {
		this.failReason = failReason;
		this.status = ScriptStatus.FAILED;
		this.expiresAt = Instant.now().truncatedTo(ChronoUnit.MICROS).plus(RETENTION);
	}
}
