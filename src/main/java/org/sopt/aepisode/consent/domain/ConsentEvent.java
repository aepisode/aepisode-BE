package org.sopt.aepisode.consent.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "consent_event")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ConsentEvent {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false)
	private Long guardianId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 100)
	private ConsentPurpose purpose;

	@Column(nullable = false, updatable = false, length = 100)
	private String policyVersion;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 100)
	private ConsentDecision decision;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	public boolean isAgreed() {
		return decision == ConsentDecision.AGREED;
	}
}
