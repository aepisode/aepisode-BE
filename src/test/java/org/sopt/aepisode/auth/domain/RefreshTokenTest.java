package org.sopt.aepisode.auth.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class RefreshTokenTest {

	private static final Instant ISSUED_AT = Instant.parse("2026-01-01T00:00:00Z");
	private static final Instant EXPIRES_AT = ISSUED_AT.plusSeconds(3600);
	private static final Instant USED_AT = ISSUED_AT.plusSeconds(60);

	@Test
	void 새로_발급한_Refresh_Token은_활성_상태이다() {
		RefreshToken token = createToken();

		assertThat(token.isActive(EXPIRES_AT.minusNanos(1))).isTrue();
		assertThat(token.getStatus()).isEqualTo(RefreshTokenStatus.ACTIVE);
	}

	@Test
	void 만료_시각에_도달하면_Refresh_Token은_사용할_수_없다() {
		RefreshToken token = createToken();

		assertThat(token.isExpired(EXPIRES_AT)).isTrue();
		assertThat(token.isActive(EXPIRES_AT)).isFalse();
		assertThatThrownBy(() -> token.markUsed(EXPIRES_AT, UUID.randomUUID()))
				.isInstanceOf(IllegalStateException.class);
		assertThat(token.getUsedAt()).isNull();
	}

	@Test
	void 발급_시각_이전에는_Refresh_Token을_사용할_수_없다() {
		RefreshToken token = createToken();

		assertThat(token.isActive(ISSUED_AT.minusSeconds(1))).isFalse();
		assertThatThrownBy(() -> token.markUsed(ISSUED_AT.minusSeconds(1), UUID.randomUUID()))
				.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void 활성_Refresh_Token을_사용하면_사용_이력이_기록된다() {
		RefreshToken token = createToken();
		UUID requestId = UUID.randomUUID();

		token.markUsed(USED_AT, requestId);

		assertThat(token.getStatus()).isEqualTo(RefreshTokenStatus.USED);
		assertThat(token.getUsedAt()).isEqualTo(USED_AT);
		assertThat(token.getRotationRequestId()).isEqualTo(requestId);
		assertThat(token.isActive(USED_AT)).isFalse();
	}

	@Test
	void 이미_사용한_Refresh_Token을_다시_사용하면_최초_사용_이력이_유지된다() {
		RefreshToken token = createToken();
		UUID requestId = UUID.randomUUID();
		token.markUsed(USED_AT, requestId);

		assertThatThrownBy(() -> token.markUsed(USED_AT.plusSeconds(1), UUID.randomUUID()))
				.isInstanceOf(IllegalStateException.class);
		assertThat(token.getUsedAt()).isEqualTo(USED_AT);
		assertThat(token.getRotationRequestId()).isEqualTo(requestId);
	}

	@Test
	void 사용된_Refresh_Token에_후속_토큰을_다시_연결해도_최초_사용_이력이_유지된다() {
		RefreshToken token = createToken();
		UUID requestId = UUID.randomUUID();
		UUID replacementId = UUID.randomUUID();
		token.markUsed(USED_AT, requestId);
		token.linkReplacement(UUID.randomUUID());

		token.linkReplacement(replacementId);

		assertThat(token.getReplacedById()).isEqualTo(replacementId);
		assertThat(token.getUsedAt()).isEqualTo(USED_AT);
		assertThat(token.getRotationRequestId()).isEqualTo(requestId);
	}

	@Test
	void 동일한_요청의_재시도는_최초_사용_시각부터_허용_시간_이내에만_가능하다() {
		RefreshToken token = createToken();
		UUID requestId = UUID.randomUUID();
		token.markUsed(USED_AT, requestId);
		token.linkReplacement(UUID.randomUUID());

		assertThat(token.matchesRotationRetry(requestId, USED_AT, 30)).isTrue();
		assertThat(token.matchesRotationRetry(requestId, USED_AT.plusSeconds(30), 30)).isTrue();
		assertThat(token.matchesRotationRetry(requestId, USED_AT.plusSeconds(30).plusNanos(1), 30)).isFalse();
		assertThat(token.matchesRotationRetry(requestId, USED_AT.minusNanos(1), 30)).isFalse();
	}

	@Test
	void 후속_토큰이_없거나_requestId가_다르면_재시도로_인정하지_않는다() {
		RefreshToken token = createToken();
		UUID requestId = UUID.randomUUID();
		token.markUsed(USED_AT, requestId);

		assertThat(token.matchesRotationRetry(requestId, USED_AT, 30)).isFalse();
		token.linkReplacement(UUID.randomUUID());
		assertThat(token.matchesRotationRetry(UUID.randomUUID(), USED_AT, 30)).isFalse();
		assertThat(token.matchesRotationRetry(null, USED_AT, 30)).isFalse();
	}

	@Test
	void 사용하지_않은_Refresh_Token에는_후속_토큰을_연결할_수_없다() {
		RefreshToken token = createToken();

		assertThatThrownBy(() -> token.linkReplacement(UUID.randomUUID()))
				.isInstanceOf(IllegalStateException.class);
		assertThat(token.getReplacedById()).isNull();
	}

	@Test
	void Refresh_Token_자신을_후속_토큰으로_연결할_수_없다() {
		RefreshToken token = createToken();
		UUID tokenId = UUID.randomUUID();
		ReflectionTestUtils.setField(token, "id", tokenId);
		token.markUsed(USED_AT, UUID.randomUUID());

		assertThatThrownBy(() -> token.linkReplacement(tokenId))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void 활성_Refresh_Token을_폐기하면_다시_사용할_수_없다() {
		RefreshToken token = createToken();

		token.revoke();
		token.revoke();

		assertThat(token.getStatus()).isEqualTo(RefreshTokenStatus.REVOKED);
		assertThat(token.isActive(USED_AT)).isFalse();
		assertThatThrownBy(() -> token.markUsed(USED_AT, UUID.randomUUID()))
				.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void 사용된_Refresh_Token에_폐기를_요청해도_사용_이력을_보존한다() {
		RefreshToken token = createToken();
		UUID requestId = UUID.randomUUID();
		token.markUsed(USED_AT, requestId);

		token.revoke();

		assertThat(token.getStatus()).isEqualTo(RefreshTokenStatus.USED);
		assertThat(token.getUsedAt()).isEqualTo(USED_AT);
		assertThat(token.getRotationRequestId()).isEqualTo(requestId);
	}

	@Test
	void 사용된_Refresh_Token의_재사용이_중복_탐지되면_최초_탐지_시각을_보존한다() {
		RefreshToken token = createToken();
		token.markUsed(USED_AT, UUID.randomUUID());
		Instant detectedAt = USED_AT.plusSeconds(60);

		token.markReuseDetected(detectedAt);
		token.markReuseDetected(detectedAt.plusSeconds(1));

		assertThat(token.getReuseDetectedAt()).isEqualTo(detectedAt);
		assertThat(token.getStatus()).isEqualTo(RefreshTokenStatus.USED);
	}

	@Test
	void 폐기된_Refresh_Token의_재사용을_탐지하면_탐지_시각을_기록한다() {
		RefreshToken token = createToken();
		token.revoke();

		token.markReuseDetected(USED_AT);

		assertThat(token.getReuseDetectedAt()).isEqualTo(USED_AT);
		assertThat(token.getStatus()).isEqualTo(RefreshTokenStatus.REVOKED);
	}

	@Test
	void 사용하지_않은_활성_Refresh_Token은_재사용으로_기록할_수_없다() {
		RefreshToken token = createToken();

		assertThatThrownBy(() -> token.markReuseDetected(USED_AT))
				.isInstanceOf(IllegalStateException.class);
		assertThat(token.getReuseDetectedAt()).isNull();
	}

	private RefreshToken createToken() {
		return new RefreshToken(UUID.randomUUID(), "a".repeat(64), ISSUED_AT, EXPIRES_AT);
	}
}
