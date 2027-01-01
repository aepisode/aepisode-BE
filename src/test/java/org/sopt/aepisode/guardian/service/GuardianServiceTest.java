package org.sopt.aepisode.guardian.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.sopt.aepisode.guardian.domain.Guardian;
import org.sopt.aepisode.guardian.dto.GuardianLoginResult;
import org.sopt.aepisode.guardian.repository.GuardianRepository;
import org.springframework.beans.BeanUtils;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class GuardianServiceTest {

	private static final Long GUARDIAN_ID = 1L;
	private static final String PROVIDER = "APPLE";
	private static final String SUBJECT = "test-subject";
	private static final String EMAIL = "test@example.com";

	@Mock
	private GuardianRepository guardianRepository;

	@InjectMocks
	private GuardianService guardianService;

	@Test
	void 기존_보호자의_로그인에서_이메일이_없으면_기존_이메일을_유지한다() {
		Guardian guardian = createGuardian(Guardian.ACTIVE_STATUS, EMAIL);
		when(guardianRepository.findForUpdateByProviderAndSubject(PROVIDER, SUBJECT)).thenReturn(Optional.of(guardian));

		assertThat(guardianService.findOrRegisterForLogin(PROVIDER, SUBJECT, null))
				.contains(new GuardianLoginResult(GUARDIAN_ID, false));
		assertThat(guardian.getLoginEmail()).isEqualTo(EMAIL);
		verify(guardianRepository).findForUpdateByProviderAndSubject(PROVIDER, SUBJECT);
		verifyNoMoreInteractions(guardianRepository);
	}

	@Test
	void 신규_보호자가_등록되면_신규_회원으로_구분한다() {
		Guardian guardian = createGuardian(Guardian.ACTIVE_STATUS, EMAIL);
		when(guardianRepository.findForUpdateByProviderAndSubject(PROVIDER, SUBJECT))
				.thenReturn(Optional.empty())
				.thenReturn(Optional.of(guardian));
		when(guardianRepository.insertIfAbsent(PROVIDER, SUBJECT, EMAIL, Guardian.ACTIVE_STATUS)).thenReturn(1);

		assertThat(guardianService.findOrRegisterForLogin(PROVIDER, SUBJECT, EMAIL))
				.contains(new GuardianLoginResult(GUARDIAN_ID, true));
	}

	@Test
	void 동시에_등록된_보호자가_있으면_기존_회원으로_구분한다() {
		Guardian guardian = createGuardian(Guardian.ACTIVE_STATUS, EMAIL);
		when(guardianRepository.findForUpdateByProviderAndSubject(PROVIDER, SUBJECT))
				.thenReturn(Optional.empty())
				.thenReturn(Optional.of(guardian));
		when(guardianRepository.insertIfAbsent(PROVIDER, SUBJECT, null, Guardian.ACTIVE_STATUS)).thenReturn(0);

		assertThat(guardianService.findOrRegisterForLogin(PROVIDER, SUBJECT, " "))
				.contains(new GuardianLoginResult(GUARDIAN_ID, false));
		assertThat(guardian.getLoginEmail()).isEqualTo(EMAIL);
	}

	@Test
	void 비활성_보호자는_이메일을_수정하거나_로그인_정보를_반환하지_않는다() {
		Guardian guardian = createGuardian("INACTIVE", EMAIL);
		when(guardianRepository.findForUpdateByProviderAndSubject(PROVIDER, SUBJECT)).thenReturn(Optional.of(guardian));

		assertThat(guardianService.findOrRegisterForLogin(PROVIDER, SUBJECT, "other@example.com")).isEmpty();
		assertThat(guardian.getLoginEmail()).isEqualTo(EMAIL);
	}

	@Test
	void 소셜_사용자_식별자가_없으면_보호자를_조회하지_않는다() {
		assertThatThrownBy(() -> guardianService.findOrRegisterForLogin(PROVIDER, " ", EMAIL))
				.isInstanceOf(IllegalArgumentException.class);
		verifyNoInteractions(guardianRepository);
	}

	@Test
	void 계정_이메일이_있으면_이메일을_반환한다() {
		when(guardianRepository.findById(GUARDIAN_ID))
				.thenReturn(Optional.of(createGuardian(Guardian.ACTIVE_STATUS, EMAIL)));

		assertThat(guardianService.findLoginEmail(GUARDIAN_ID)).contains(EMAIL);
	}

	@Test
	void 계정_이메일이_없으면_빈_값을_반환한다() {
		when(guardianRepository.findById(GUARDIAN_ID))
				.thenReturn(Optional.of(createGuardian(Guardian.ACTIVE_STATUS, null)));

		assertThat(guardianService.findLoginEmail(GUARDIAN_ID)).isEmpty();
	}

	private Guardian createGuardian(String status, String email) {
		Guardian guardian = BeanUtils.instantiateClass(Guardian.class);
		ReflectionTestUtils.setField(guardian, "id", GUARDIAN_ID);
		ReflectionTestUtils.setField(guardian, "status", status);
		ReflectionTestUtils.setField(guardian, "loginEmail", email);
		return guardian;
	}
}
