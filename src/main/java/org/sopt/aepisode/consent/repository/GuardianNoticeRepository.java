package org.sopt.aepisode.consent.repository;

import java.util.Optional;
import org.sopt.aepisode.consent.domain.GuardianNotice;
import org.sopt.aepisode.consent.domain.GuardianNoticeStatus;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GuardianNoticeRepository extends JpaRepository<GuardianNotice, Long> {

    Optional<GuardianNotice> findFirstByGuardianIdOrderByIdDesc(Long guardianId);

    Optional<GuardianNotice> findFirstByGuardianIdAndStatusOrderBySentAtDescIdDesc(
            Long guardianId, GuardianNoticeStatus status);

    boolean existsByGuardianIdAndStatus(Long guardianId, GuardianNoticeStatus status);
}
