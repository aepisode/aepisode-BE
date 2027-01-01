package org.sopt.aepisode.star.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

// 별이 바뀔 때마다 한 행을 쌓는다. 남은 별은 delta를 모두 더한 값이다.
// 차감과 반환에 쓰는 production_id는 동화 제작을 만들 때 추가한다.
@Entity
@Table(name = "star_entry")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StarEntry {

	private static final int DAILY_AMOUNT = 1;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false)
	private Long guardianId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 100)
	private StarEntryType entryType;

	@Column(nullable = false, updatable = false)
	private int delta;

	@Column(nullable = false, updatable = false)
	private LocalDate businessDate;

	@Column(nullable = false, updatable = false, length = 100)
	private String eventKey;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	private StarEntry(
			Long guardianId, StarEntryType entryType, int delta, LocalDate businessDate, String eventKey, Instant createdAt) {
		this.guardianId = guardianId;
		this.entryType = entryType;
		this.delta = delta;
		this.businessDate = businessDate;
		this.eventKey = eventKey;
		this.createdAt = createdAt;
	}

	public static StarEntry dailyGrant(Long guardianId, LocalDate date, Instant createdAt) {
		return new StarEntry(
				guardianId, StarEntryType.GRANT, DAILY_AMOUNT, date, dailyGrantKey(guardianId, date), createdAt);
	}

	public static StarEntry expiry(Long guardianId, int remaining, LocalDate date, Instant createdAt) {
		return new StarEntry(
				guardianId, StarEntryType.EXPIRY, -remaining, date, "EXPIRY:" + guardianId + ":" + date, createdAt);
	}

	// event_key는 유일해야 하므로, 같은 날 지급을 두 번 저장할 수 없다.
	public static String dailyGrantKey(Long guardianId, LocalDate date) {
		return "DAILY_GRANT:" + guardianId + ":" + date;
	}
}
