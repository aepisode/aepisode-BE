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
import org.sopt.aepisode.global.entity.BaseTimeEntity;

@Entity
@Table(name = "story")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Story extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(updatable = false)
    private Long ownerId;

    // 대본이 지워지면 DB가 비운다. 먼저 읽어 둔 값을 다시 저장해 되살리지 않도록 수정하지 않는다.
    @Column(updatable = false)
    private Long scriptId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 100)
    private StoryKind kind;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 100)
    private StoryStatus status;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String title;

    // 대본 AI가 주제를 쓰기 전까지는 비어 있다.
    @Column(columnDefinition = "TEXT")
    private String topic;

    @Column(columnDefinition = "TEXT")
    private String coverKey;

    private Instant publishedAt;

    private Instant hiddenAt;

    public static Story personal(Long ownerId, Long scriptId, String title) {
        Story story = new Story();
        story.ownerId = ownerId;
        story.scriptId = scriptId;
        story.kind = StoryKind.PERSONAL;
        story.status = StoryStatus.PROCESSING;
        story.title = title;
        return story;
    }

    public boolean isCompleted() {
        return status == StoryStatus.COMPLETED;
    }

    public void restart() {
        this.status = StoryStatus.PROCESSING;
    }

    public void fail() {
        this.status = StoryStatus.FAILED;
    }
}
