package org.sopt.aepisode.auth.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class AuthSessionTest {

	private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
	private static final Instant EXPIRES_AT = NOW.plusSeconds(3600);

	@Test
	void 폐기되지_않고_만료_전이면_세션은_활성_상태이다() {
		AuthSession session = new AuthSession(1L, EXPIRES_AT);

		assertThat(session.isActive(EXPIRES_AT.minusNanos(1))).isTrue();
		assertThat(session.isExpired(NOW)).isFalse();
		assertThat(session.isRevoked()).isFalse();
	}

	@Test
	void 만료_시각에_도달하면_세션은_만료된다() {
		AuthSession session = new AuthSession(1L, EXPIRES_AT);

		assertThat(session.isExpired(EXPIRES_AT)).isTrue();
		assertThat(session.isActive(EXPIRES_AT)).isFalse();
		assertThat(session.isActive(EXPIRES_AT.plusSeconds(1))).isFalse();
	}

	@Test
	void 세션을_폐기하면_만료_전이라도_활성_상태가_아니다() {
		AuthSession session = new AuthSession(1L, EXPIRES_AT);

		session.revoke(NOW, "LOGOUT");

		assertThat(session.isRevoked()).isTrue();
		assertThat(session.isActive(NOW)).isFalse();
		assertThat(session.getRevokedAt()).isEqualTo(NOW);
		assertThat(session.getRevokeReason()).isEqualTo("LOGOUT");
	}

	@Test
	void 세션을_중복_폐기하면_최초_폐기_이력이_유지된다() {
		AuthSession session = new AuthSession(1L, EXPIRES_AT);
		session.revoke(NOW, "LOGOUT");

		session.revoke(NOW.plusSeconds(1), "REUSE_DETECTED");

		assertThat(session.getRevokedAt()).isEqualTo(NOW);
		assertThat(session.getRevokeReason()).isEqualTo("LOGOUT");
	}

	@Test
	void 활성_세션의_만료_시각을_갱신하면_기존_만료_시각이_지나도_활성_상태를_유지한다() {
		AuthSession session = new AuthSession(1L, EXPIRES_AT);
		Instant newExpiresAt = EXPIRES_AT.plusSeconds(3600);

		session.renewExpiration(NOW, newExpiresAt);

		assertThat(session.getExpiresAt()).isEqualTo(newExpiresAt);
		assertThat(session.isActive(EXPIRES_AT)).isTrue();
		assertThat(session.isExpired(newExpiresAt)).isTrue();
	}

	@Test
	void 만료된_세션은_만료_시각을_갱신할_수_없다() {
		AuthSession session = new AuthSession(1L, EXPIRES_AT);

		assertThatThrownBy(() -> session.renewExpiration(EXPIRES_AT, EXPIRES_AT.plusSeconds(3600)))
				.isInstanceOf(IllegalStateException.class);
		assertThat(session.getExpiresAt()).isEqualTo(EXPIRES_AT);
	}

	@Test
	void 폐기된_세션은_만료_시각을_갱신할_수_없다() {
		AuthSession session = new AuthSession(1L, EXPIRES_AT);
		session.revoke(NOW, "LOGOUT");

		assertThatThrownBy(() -> session.renewExpiration(NOW, EXPIRES_AT.plusSeconds(3600)))
				.isInstanceOf(IllegalStateException.class);
		assertThat(session.getExpiresAt()).isEqualTo(EXPIRES_AT);
	}

	@ParameterizedTest
	@ValueSource(longs = {0, -1})
	void 새로운_만료_시각이_현재_시각_이후가_아니면_갱신할_수_없다(long seconds) {
		AuthSession session = new AuthSession(1L, EXPIRES_AT);

		assertThatThrownBy(() -> session.renewExpiration(NOW, NOW.plusSeconds(seconds)))
				.isInstanceOf(IllegalArgumentException.class);
		assertThat(session.getExpiresAt()).isEqualTo(EXPIRES_AT);
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {" "})
	void 폐기_사유가_없으면_세션을_폐기할_수_없다(String reason) {
		AuthSession session = new AuthSession(1L, EXPIRES_AT);

		assertThatThrownBy(() -> session.revoke(NOW, reason))
				.isInstanceOf(IllegalArgumentException.class);
		assertThat(session.isActive(NOW)).isTrue();
	}
}
