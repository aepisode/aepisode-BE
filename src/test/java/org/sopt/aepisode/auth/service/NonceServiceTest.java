package org.sopt.aepisode.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Base64;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class NonceServiceTest {

	private static final String TEST_NONCE = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";

	private final NonceService nonceService = new NonceService();

	@Test
	void Nonce를_생성하면_32바이트의_난수가_Base64_URL_문자열로_반환된다() {
		String nonce = nonceService.generateNonce();

		assertThat(nonce).hasSize(43).matches("[A-Za-z0-9_-]+");
		assertThat(Base64.getUrlDecoder().decode(nonce)).hasSize(32);
		assertThat(nonceService.hasValidNonceFormat(nonce)).isTrue();
	}

	@Test
	void Nonce를_반복해서_생성하면_서로_다른_Nonce가_반환된다() {
		List<String> nonces = IntStream.range(0, 100)
				.mapToObj(index -> nonceService.generateNonce())
				.toList();

		assertThat(nonces).doesNotHaveDuplicates();
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {" ", "invalid-nonce", "header.payload.signature"})
	void Nonce가_없거나_길이가_잘못되면_형식_검증에_실패한다(String nonce) {
		assertThat(nonceService.hasValidNonceFormat(nonce)).isFalse();
	}

	@ParameterizedTest
	@ValueSource(strings = {"+", "/", ".", " ", "\n"})
	void Base64_URL에서_허용하지_않는_문자가_포함되면_형식_검증에_실패한다(String invalidCharacter) {
		String nonce = invalidCharacter + TEST_NONCE.substring(1);

		assertThat(nonceService.hasValidNonceFormat(nonce)).isFalse();
	}

	@Test
	void 패딩이_포함된_Nonce는_형식_검증에_실패한다() {
		assertThat(nonceService.hasValidNonceFormat(TEST_NONCE + "=")).isFalse();
	}

	@Test
	void 정규_Base64_URL_인코딩이_아닌_Nonce는_형식_검증에_실패한다() {
		assertThat(nonceService.hasValidNonceFormat(TEST_NONCE.substring(0, 42) + "B")).isFalse();
	}
}
