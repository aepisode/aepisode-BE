package org.sopt.aepisode.story.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.sopt.aepisode.global.entity.BaseTimeEntity;
import org.sopt.aepisode.script.domain.ScriptContent;

@Entity
@Table(name = "production")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Production extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long storyId;

    @Column(nullable = false, updatable = false, length = 100)
    private String requestKey;

    @Column(updatable = false)
    private Long scriptId;

    // 제작 중에 대본이 지워져도 그림과 음성을 만들 수 있도록 접수할 때의 내용을 남긴다.
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(updatable = false, columnDefinition = "jsonb")
    private ScriptContent scriptContent;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 100)
    private ProductionStatus status;

    @Enumerated(EnumType.STRING)
    @Column(length = 100)
    private ProductionFailureCode failureCode;

    private Instant finishedAt;

    public Production(Long storyId, String requestKey, Long scriptId, ScriptContent scriptContent) {
        this.storyId = storyId;
        this.requestKey = requestKey;
        this.scriptId = scriptId;
        this.scriptContent = scriptContent;
        this.status = ProductionStatus.PROCESSING;
    }

    public boolean isProcessing() {
        return status == ProductionStatus.PROCESSING;
    }

    public void fail(ProductionFailureCode failureCode) {
        this.status = ProductionStatus.FAILED;
        this.failureCode = failureCode;
        this.finishedAt = Instant.now();
    }
}
