package org.sopt.aepisode.child.service;

import java.time.YearMonth;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.child.exception.ChildErrorCode;
import org.sopt.aepisode.child.repository.ChildRepository;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ChildService {

	private final ChildRepository childRepository;

	@Transactional(readOnly = true)
	public ChildProfile getProfile(Long guardianId) {
		return childRepository.findByGuardianId(guardianId)
				.map(child -> new ChildProfile(
						child.getNickname(),
						YearMonth.of(child.getBirthYear(), child.getBirthMonth()),
						child.getGender()
				))
				.orElseThrow(() -> new BusinessException(ChildErrorCode.CHILD_NOT_FOUND));
	}
}
