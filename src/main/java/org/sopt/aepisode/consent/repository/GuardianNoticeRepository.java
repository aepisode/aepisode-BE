package org.sopt.aepisode.consent.repository;

import jakarta.persistence.LockModeType;
import org.sopt.aepisode.consent.domain.GuardianNotice;
import org.sopt.aepisode.consent.domain.GuardianNoticeStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface GuardianNoticeRepository extends JpaRepository<GuardianNotice, Long> {

    Optional<GuardianNotice> findFirstByGuardianIdOrderByIdDesc(Long guardianId);

    Optional<GuardianNotice> findFirstByGuardianIdAndStatusOrderBySentAtDescIdDesc(
            Long guardianId, GuardianNoticeStatus status
    );

    Optional<GuardianNotice> findFirstByGuardianIdAndRepliedAtIsNotNullOrderByRepliedAtDescIdDesc(Long guardianId);

    boolean existsByGuardianIdAndStatus(Long guardianId, GuardianNoticeStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select n from GuardianNotice n where n.id = :noticeId")
    Optional<GuardianNotice> findForUpdateById(@Param("noticeId") Long noticeId);
}
