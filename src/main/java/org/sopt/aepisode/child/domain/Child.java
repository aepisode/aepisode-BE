package org.sopt.aepisode.child.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.sopt.aepisode.global.entity.BaseTimeEntity;

@Entity
@Table(name = "child")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Child extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false)
	private Long guardianId;

	@Column(nullable = false, length = 10)
	private String nickname;

	@Column(nullable = false)
	private int birthYear;

	@Column(nullable = false)
	private int birthMonth;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 100)
	private Gender gender;

	public Child(Long guardianId, String nickname, int birthYear, int birthMonth, Gender gender) {
		this.guardianId = guardianId;
		this.nickname = nickname;
		this.birthYear = birthYear;
		this.birthMonth = birthMonth;
		this.gender = gender;
	}
}
