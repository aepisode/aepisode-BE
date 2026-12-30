package org.sopt.aepisode.auth.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.sopt.aepisode.auth.domain.Nonce;
import org.sopt.aepisode.auth.domain.SocialProvider;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.auth.service.NonceService;
import org.sopt.aepisode.global.config.JpaAuditingConfig;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
@Import({JpaAuditingConfig.class, NonceService.class})
@ActiveProfiles("test")
class NonceRepositoryTest {

	@Autowired
	private NonceRepository repository;

	@Autowired
	private NonceService nonceService;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@ParameterizedTest
	@EnumSource(SocialProvider.class)
	void Nonce를_발급하면_제공자와_해시와_만료_시각이_저장된다(SocialProvider provider) throws Exception {
		Instant beforeIssue = Instant.now().truncatedTo(ChronoUnit.MICROS);
		String nonce = nonceService.issueNonce(provider);
		Instant afterIssue = Instant.now();
		entityManager.clear();

		Nonce savedNonce = repository.findById(hashNonce(nonce)).orElseThrow();
		assertThat(savedNonce.getNonceHash()).hasSize(64).isNotEqualTo(nonce);
		assertThat(savedNonce.getProvider()).isEqualTo(provider);
		assertThat(savedNonce.getExpiresAt()).isBetween(beforeIssue.plusSeconds(300), afterIssue.plusSeconds(300));
		nonceService.validateIssuedNonce(provider, nonce);
	}

	@Test
	void 다른_제공자에게_발급한_Nonce는_사용할_수_없다() throws Exception {
		String nonce = nonceService.issueNonce(SocialProvider.APPLE);

		assertThatThrownBy(() -> nonceService.validateIssuedNonce(SocialProvider.GOOGLE, nonce))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS));
		assertThatThrownBy(() -> nonceService.consumeNonce(SocialProvider.GOOGLE, nonce))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS));

		assertThat(repository.existsById(hashNonce(nonce))).isTrue();
	}

	@Test
	void 발급되지_않은_Nonce는_사용할_수_없다() {
		String nonce = nonceService.generateNonce();

		assertThatThrownBy(() -> nonceService.validateIssuedNonce(SocialProvider.GOOGLE, nonce))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS));
		assertThatThrownBy(() -> nonceService.consumeNonce(SocialProvider.GOOGLE, nonce))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS));
	}

	@Test
	void 만료된_Nonce는_검증하거나_소비할_수_없다() throws Exception {
		String nonce = nonceService.generateNonce();
		repository.saveAndFlush(new Nonce(hashNonce(nonce), SocialProvider.APPLE, Instant.now().minusSeconds(1)));
		entityManager.clear();

		assertThatThrownBy(() -> nonceService.validateIssuedNonce(SocialProvider.APPLE, nonce))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS));
		assertThatThrownBy(() -> nonceService.consumeNonce(SocialProvider.APPLE, nonce))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS));
	}

	@Test
	void 새_Nonce를_발급하면_만료된_Nonce만_정리된다() throws Exception {
		String expiredNonceHash = hashNonce(nonceService.generateNonce());
		repository.saveAndFlush(new Nonce(expiredNonceHash, SocialProvider.APPLE, Instant.now().minusSeconds(1)));
		String firstNonce = nonceService.issueNonce(SocialProvider.APPLE);
		String secondNonce = nonceService.issueNonce(SocialProvider.GOOGLE);
		entityManager.clear();

		assertThat(repository.existsById(expiredNonceHash)).isFalse();
		assertThat(repository.existsById(hashNonce(firstNonce))).isTrue();
		assertThat(repository.existsById(hashNonce(secondNonce))).isTrue();
	}

	@Test
	void Nonce를_소비하면_삭제되어_재사용할_수_없다() throws Exception {
		String nonce = nonceService.issueNonce(SocialProvider.APPLE);
		entityManager.clear();

		nonceService.consumeNonce(SocialProvider.APPLE, nonce);
		assertThat(repository.existsById(hashNonce(nonce))).isFalse();
		assertThatThrownBy(() -> nonceService.consumeNonce(SocialProvider.APPLE, nonce))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS));
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void 같은_Nonce를_동시에_소비하면_한_요청만_성공한다() throws Exception {
		String nonce = nonceService.issueNonce(SocialProvider.GOOGLE);
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Future<Boolean> first = executor.submit(() -> consumeConcurrently(nonce, ready, start));
			Future<Boolean> second = executor.submit(() -> consumeConcurrently(nonce, ready, start));
			assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
			start.countDown();

			assertThat(List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
					.containsExactlyInAnyOrder(true, false);
			assertThat(repository.existsById(hashNonce(nonce))).isFalse();
		} finally {
			start.countDown();
			executor.shutdownNow();
			try {
				assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
			} finally {
				repository.deleteById(hashNonce(nonce));
			}
		}
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void Nonce_소비_후_상위_트랜잭션이_롤백되면_소비도_취소된다() throws Exception {
		String nonce = nonceService.issueNonce(SocialProvider.APPLE);
		String nonceHash = hashNonce(nonce);
		try {
			new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
				nonceService.consumeNonce(SocialProvider.APPLE, nonce);
				assertThat(repository.existsById(nonceHash)).isFalse();
				status.setRollbackOnly();
			});

			nonceService.validateIssuedNonce(SocialProvider.APPLE, nonce);
			nonceService.consumeNonce(SocialProvider.APPLE, nonce);
			assertThat(repository.existsById(nonceHash)).isFalse();
		} finally {
			repository.deleteById(nonceHash);
		}
	}

	private boolean consumeConcurrently(String nonce, CountDownLatch ready, CountDownLatch start) throws InterruptedException {
		ready.countDown();
		if (!start.await(10, TimeUnit.SECONDS)) {
			throw new IllegalStateException("동시 소비 시작 대기 시간 초과");
		}
		try {
			nonceService.consumeNonce(SocialProvider.GOOGLE, nonce);
			return true;
		} catch (BusinessException exception) {
			assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_CREDENTIALS);
			return false;
		}
	}

	private String hashNonce(String nonce) throws Exception {
		return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(nonce.getBytes(StandardCharsets.UTF_8)));
	}
}
