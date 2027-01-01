package org.sopt.aepisode.consent.repository;

import java.util.Optional;
import org.sopt.aepisode.consent.domain.ConsentEvent;
import org.sopt.aepisode.consent.domain.ConsentPurpose;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConsentEventRepository extends JpaRepository<ConsentEvent, Long> {

	// 동의를 바꿀 때마다 행이 쌓이므로 가장 최근 행이 지금 상태다.
	Optional<ConsentEvent> findFirstByGuardianIdAndPurposeOrderByCreatedAtDescIdDesc(
			Long guardianId, ConsentPurpose purpose);
}
