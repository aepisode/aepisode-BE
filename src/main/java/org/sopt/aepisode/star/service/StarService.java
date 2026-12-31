package org.sopt.aepisode.star.service;

import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.star.exception.StarErrorCode;
import org.sopt.aepisode.star.repository.StarEntryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class StarService {

	private final StarEntryRepository starEntryRepository;

	@Transactional(readOnly = true)
	public void checkHasStar(Long guardianId) {
		if (starEntryRepository.sumDeltaByGuardianId(guardianId) < 1) {
			throw new BusinessException(StarErrorCode.NO_STAR);
		}
	}
}
