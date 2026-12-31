package org.sopt.aepisode.star.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

// 지금은 남은 별을 세는 데 필요한 값만 둔다. 지급과 차감을 만들 때 나머지 컬럼을 추가한다.
@Entity
@Table(name = "star_entry")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StarEntry {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false)
	private Long guardianId;

	@Column(nullable = false, updatable = false)
	private int delta;
}
