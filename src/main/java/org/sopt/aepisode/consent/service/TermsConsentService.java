package org.sopt.aepisode.consent.service;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.consent.domain.ConsentDecision;
import org.sopt.aepisode.consent.domain.ConsentEvent;
import org.sopt.aepisode.consent.domain.ConsentPurpose;
import org.sopt.aepisode.consent.domain.Terms;
import org.sopt.aepisode.consent.dto.request.SaveConsentsRequest.Agreement;
import org.sopt.aepisode.consent.dto.response.GetTermsResponse;
import org.sopt.aepisode.consent.dto.response.SaveConsentsResponse;
import org.sopt.aepisode.consent.exception.ConsentErrorCode;
import org.sopt.aepisode.consent.repository.ConsentEventRepository;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.global.exception.CommonErrorCode;
import org.sopt.aepisode.guardian.service.GuardianService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TermsConsentService implements RequiredTermsConsentReader {

	private final ConsentEventRepository consentEventRepository;
	private final GuardianService guardianService;

	public GetTermsResponse getTerms() {
		return GetTermsResponse.current();
	}

	@Transactional
	public SaveConsentsResponse saveConsents(Long guardianId, List<Agreement> agreements) {
		Map<Terms, Boolean> agreedByTerms = toAgreedByTerms(agreements);
		// 필수 약관이 요청에 아예 없으면 그 약관이 추가되기 전의 목록을 앱이 보여 준 경우다. 거절과 구분해 다시 조회하게 한다.
		if (!agreedByTerms.keySet().containsAll(Terms.requiredTerms())) {
			throw new BusinessException(ConsentErrorCode.TERMS_CHANGED);
		}
		if (!Terms.requiredTerms().stream().allMatch(agreedByTerms::get)) {
			throw new BusinessException(ConsentErrorCode.REQUIRED_TERMS_NOT_AGREED);
		}
		// 같은 요청이 동시에 오면 둘 다 이력이 없다고 보고 두 번 저장할 수 있어, 보호자 행을 잠그고 확인한다.
		if (!guardianService.lockActiveGuardian(guardianId)) {
			throw new BusinessException(AuthErrorCode.INVALID_LOGIN);
		}
		agreedByTerms.forEach((terms, agreed) -> saveIfChanged(guardianId, terms, agreed));
		return SaveConsentsResponse.saved();
	}

	// 가입할 때 최신 버전인지는 저장하면서 확인했다. 여기서는 지금 동의한 상태인지만 본다.
	@Override
	@Transactional(readOnly = true)
	public boolean hasCompletedRequiredTerms(Long guardianId) {
		return Terms.requiredTerms().stream().allMatch(terms -> consentEventRepository
				.findFirstByGuardianIdAndPurposeOrderByCreatedAtDescIdDesc(guardianId, terms.getPurpose())
				.map(ConsentEvent::isAgreed)
				.orElse(false));
	}

	private Map<Terms, Boolean> toAgreedByTerms(List<Agreement> agreements) {
		Map<Terms, Boolean> agreedByTerms = new EnumMap<>(Terms.class);
		for (Agreement agreement : agreements) {
			// 약관이 바뀌면 ID도 바뀐다. 모르는 ID는 앱이 예전 약관을 보여 준 경우다.
			Terms terms = Terms.findById(agreement.termsId())
					.orElseThrow(() -> new BusinessException(ConsentErrorCode.TERMS_CHANGED));
			// 같은 약관이 두 번 오면 어느 쪽이 부모의 뜻인지 알 수 없어 거부한다.
			if (!terms.isAgreeable() || agreedByTerms.put(terms, agreement.agreed()) != null) {
				throw new BusinessException(CommonErrorCode.INVALID_INPUT);
			}
		}
		return agreedByTerms;
	}

	private void saveIfChanged(Long guardianId, Terms terms, boolean agreed) {
		ConsentPurpose purpose = terms.getPurpose();
		ConsentDecision decision = agreed ? ConsentDecision.AGREED : ConsentDecision.DECLINED;
		boolean alreadySaved = consentEventRepository
				.findFirstByGuardianIdAndPurposeOrderByCreatedAtDescIdDesc(guardianId, purpose)
				.filter(event -> event.isSame(terms.getVersion(), decision))
				.isPresent();
		if (!alreadySaved) {
			consentEventRepository.save(new ConsentEvent(guardianId, purpose, terms.getVersion(), decision));
		}
	}
}
