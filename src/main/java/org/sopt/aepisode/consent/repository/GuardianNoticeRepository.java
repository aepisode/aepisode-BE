package org.sopt.aepisode.consent.repository;

import jakarta.persistence.LockModeType;
import org.sopt.aepisode.consent.domain.GuardianNotice;
import org.sopt.aepisode.consent.domain.GuardianNoticeStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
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

    Optional<GuardianNotice> findFirstByGuardianIdAndStatusOrderByIdDesc(Long guardianId, GuardianNoticeStatus status);

    // 결과를 모르는 발송은 다시 시도할 때만 바뀌므로 updated_at을 마지막 시도 시각으로 쓴다.
    @Modifying
    @Query("update GuardianNotice n set n.updatedAt = :attemptedAt where n.id = :noticeId")
    void updateLastAttemptedAt(@Param("noticeId") Long noticeId, @Param("attemptedAt") LocalDateTime attemptedAt);
}
