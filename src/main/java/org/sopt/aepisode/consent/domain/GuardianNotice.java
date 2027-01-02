package org.sopt.aepisode.consent.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.sopt.aepisode.global.entity.BaseTimeEntity;

@Entity
@Table(name = "guardian_notice")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class GuardianNotice extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long guardianId;

    @Column(nullable = false, updatable = false, length = 100)
    private String channel;

    @Column(nullable = false, updatable = false, columnDefinition = "TEXT")
    private String recipientEmail;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 100)
    private GuardianNoticeStatus status;

    @Column(nullable = false, updatable = false)
    private OffsetDateTime legalGuardianCheckedAt;

    private OffsetDateTime sentAt;

    private OffsetDateTime repliedAt;

    private GuardianNotice(Long guardianId, String recipientEmail,
                           OffsetDateTime legalGuardianCheckedAt, GuardianNoticeStatus status,
                           OffsetDateTime sentAt) {
        this.guardianId = guardianId;
        this.channel = "EMAIL";
        this.recipientEmail = recipientEmail;
        this.legalGuardianCheckedAt = legalGuardianCheckedAt;
        this.status = status;
        this.sentAt = sentAt;
    }

    public static GuardianNotice sent(Long guardianId, String recipientEmail,
                                      OffsetDateTime legalGuardianCheckedAt, OffsetDateTime sentAt) {
        return new GuardianNotice(guardianId, recipientEmail, legalGuardianCheckedAt,
                GuardianNoticeStatus.SENT, Objects.requireNonNull(sentAt));
    }

    public static GuardianNotice failed(Long guardianId, String recipientEmail,
                                        OffsetDateTime legalGuardianCheckedAt) {
        return new GuardianNotice(guardianId, recipientEmail, legalGuardianCheckedAt,
                GuardianNoticeStatus.FAILED, null);
    }

    public static GuardianNotice pending(Long guardianId, String recipientEmail,
                                         OffsetDateTime legalGuardianCheckedAt) {
        return new GuardianNotice(guardianId, recipientEmail, legalGuardianCheckedAt,
                GuardianNoticeStatus.PENDING, null);
    }

    public void markSent(OffsetDateTime sentAt) {
        requirePending();
        this.sentAt = Objects.requireNonNull(sentAt, "발송 성공 시각이 필요합니다.");
        this.status = GuardianNoticeStatus.SENT;
    }

    public void markFailed() {
        requirePending();
        this.status = GuardianNoticeStatus.FAILED;
    }

    public void markUnconfirmed() {
        requirePending();
        this.status = GuardianNoticeStatus.UNCONFIRMED;
    }

    private void requirePending() {
        if (status != GuardianNoticeStatus.PENDING) {
            throw new IllegalStateException("발송 대기 중인 이력만 결과를 기록할 수 있습니다.");
        }
    }
}
