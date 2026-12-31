package org.sopt.aepisode.script.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.sopt.aepisode.global.entity.BaseTimeEntity;

@Entity
@Table(name = "script_daily_usage")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ScriptDailyUsage extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false)
	private Long guardianId;

	@Column(nullable = false, updatable = false)
	private LocalDate usageDate;

	@Column(nullable = false)
	private int generationCount;
}
