package org.sopt.aepisode.guardian.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.sopt.aepisode.global.entity.BaseTimeEntity;

@Entity
@Table(name = "guardian")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Guardian extends BaseTimeEntity {

	public static final String ACTIVE_STATUS = "ACTIVE";

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false, length = 100)
	private String provider;

	@Column(nullable = false, updatable = false, columnDefinition = "TEXT")
	private String subject;

	@Column(columnDefinition = "TEXT")
	private String loginEmail;

	@Column(nullable = false, length = 100)
	private String status;

	public boolean isActive() {
		return ACTIVE_STATUS.equals(status);
	}

	public void updateLoginEmail(String loginEmail) {
		if (loginEmail != null && !loginEmail.isBlank()) {
			this.loginEmail = loginEmail;
		}
	}
}
