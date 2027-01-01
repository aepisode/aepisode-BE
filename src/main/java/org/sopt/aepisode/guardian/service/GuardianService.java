package org.sopt.aepisode.guardian.service;

import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.guardian.domain.Guardian;
import org.sopt.aepisode.guardian.dto.GuardianLoginResult;
import org.sopt.aepisode.guardian.repository.GuardianRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GuardianService {

	private final GuardianRepository guardianRepository;

	@Transactional
	public Optional<GuardianLoginResult> findOrRegisterForLogin(String provider, String subject, String loginEmail) {
		if (provider == null || provider.isBlank() || subject == null || subject.isBlank()) {
			throw new IllegalArgumentException("소셜 제공자와 사용자 식별자가 필요합니다.");
		}
		String email = loginEmail == null || loginEmail.isBlank() ? null : loginEmail;
		Optional<Guardian> existing = guardianRepository.findForUpdateByProviderAndSubject(provider, subject);

		boolean isNewUser = false;
		if (existing.isEmpty()) {
			isNewUser = guardianRepository.insertIfAbsent(provider, subject, email, Guardian.ACTIVE_STATUS) == 1;
		}
		Guardian guardian = existing.orElseGet(() -> guardianRepository.findForUpdateByProviderAndSubject(provider, subject)
				.orElseThrow());
		if (!guardian.isActive()) {
			return Optional.empty();
		}

		guardian.updateLoginEmail(email);

		return Optional.of(new GuardianLoginResult(guardian.getId(), isNewUser));
	}

	@Transactional(readOnly = true)
	public Optional<String> findLoginEmail(Long guardianId) {
		return guardianRepository.findById(guardianId).map(Guardian::getLoginEmail);
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public boolean lockActiveGuardian(Long guardianId) {
		return guardianRepository.findForUpdateById(guardianId)
				.filter(Guardian::isActive)
				.isPresent();
	}
}
