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
@Entity
@Table(name = "star_entry")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StarEntry {

	private static final int DAILY_AMOUNT = 1;
	private static final int PRODUCTION_COST = 1;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false)
	private Long guardianId;

	// 차감과 반환에만 있다. DB가 제작 1건에 차감과 반환을 한 번씩만 허용한다.
	@Column(updatable = false)
	private Long productionId;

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
			Long guardianId, Long productionId, StarEntryType entryType, int delta, LocalDate businessDate,
			String eventKey, Instant createdAt) {
		this.guardianId = guardianId;
		this.productionId = productionId;
		this.entryType = entryType;
		this.delta = delta;
		this.businessDate = businessDate;
		this.eventKey = eventKey;
		this.createdAt = createdAt;
	}

	public static StarEntry dailyGrant(Long guardianId, LocalDate date, Instant createdAt) {
		return new StarEntry(
				guardianId, null, StarEntryType.GRANT, DAILY_AMOUNT, date, dailyGrantKey(guardianId, date), createdAt);
	}

	public static StarEntry expiry(Long guardianId, int remaining, LocalDate date, Instant createdAt) {
		return new StarEntry(
				guardianId, null, StarEntryType.EXPIRY, -remaining, date, "EXPIRY:" + guardianId + ":" + date, createdAt);
	}

	public static StarEntry use(Long guardianId, Long productionId, LocalDate date, Instant createdAt) {
		return new StarEntry(guardianId, productionId, StarEntryType.USE, -PRODUCTION_COST, date,
				"USE:" + productionId, createdAt);
	}

	public static StarEntry refund(Long guardianId, Long productionId, LocalDate date, Instant createdAt) {
		return new StarEntry(guardianId, productionId, StarEntryType.REFUND, PRODUCTION_COST, date,
				"REFUND:" + productionId, createdAt);
	}

	// event_key는 유일해야 하므로, 같은 날 지급을 두 번 저장할 수 없다.
	public static String dailyGrantKey(Long guardianId, LocalDate date) {
		return "DAILY_GRANT:" + guardianId + ":" + date;
	}
}
