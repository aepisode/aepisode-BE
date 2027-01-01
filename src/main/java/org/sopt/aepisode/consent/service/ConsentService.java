package org.sopt.aepisode.consent.service;

import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.consent.domain.ConsentEvent;
import org.sopt.aepisode.consent.domain.ConsentPurpose;
import org.sopt.aepisode.consent.exception.ConsentErrorCode;
import org.sopt.aepisode.consent.repository.ConsentEventRepository;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ConsentService {

	private final ConsentEventRepository consentEventRepository;

	@Transactional(readOnly = true)
	public void checkExternalAiConsent(Long guardianId) {
		boolean agreed = consentEventRepository
				.findFirstByGuardianIdAndPurposeOrderByCreatedAtDescIdDesc(guardianId, ConsentPurpose.EXTERNAL_AI)
				.map(ConsentEvent::isAgreed)
				.orElse(false);
		if (!agreed) {
			throw new BusinessException(ConsentErrorCode.EXTERNAL_AI_CONSENT_REQUIRED);
		}
	}
}
