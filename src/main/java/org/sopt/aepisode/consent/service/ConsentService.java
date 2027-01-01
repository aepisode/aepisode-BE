package org.sopt.aepisode.consent.service;

import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.consent.domain.ConsentEvent;
import org.sopt.aepisode.consent.domain.ConsentPurpose;
import org.sopt.aepisode.consent.domain.GuardianNoticeStatus;
import org.sopt.aepisode.consent.exception.ConsentErrorCode;
import org.sopt.aepisode.consent.repository.ConsentEventRepository;
import org.sopt.aepisode.consent.repository.GuardianNoticeRepository;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ConsentService {

	private final ConsentEventRepository consentEventRepository;
	private final GuardianNoticeRepository guardianNoticeRepository;
	private final RequiredTermsConsentReader requiredTermsConsentReader;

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

	// 한 번이라도 발송에 성공했으면 다음 단계로 안내했으므로, 그 뒤 다시 보내기에 실패해도 마친 것으로 본다.
	// 법정대리인 확인은 메일을 보낼 때 이미 검사한다. 발송 이력이 있으면 확인을 마친 것이므로 여기서 다시 검사하지 않는다.
	@Transactional(readOnly = true)
	public boolean hasCompletedGuardianConsent(Long guardianId) {
		return requiredTermsConsentReader.hasCompletedRequiredTerms(guardianId)
				&& guardianNoticeRepository.existsByGuardianIdAndStatus(guardianId, GuardianNoticeStatus.SENT);
	}
}
