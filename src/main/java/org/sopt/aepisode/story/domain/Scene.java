package org.sopt.aepisode.story.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.sopt.aepisode.global.entity.BaseTimeEntity;

// 1~5는 공통 장면, 6~7은 첫 번째 선택지의 결말, 8~9는 두 번째 선택지의 결말이다.
@Entity
@Table(name = "scene")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Scene extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long storyId;

    @Column(updatable = false)
    private Long optionId;

    @Column(nullable = false, updatable = false)
    private int sequenceNo;

    @Column(nullable = false, updatable = false, columnDefinition = "TEXT")
    private String narration;

    public Scene(Long storyId, Long optionId, int sequenceNo, String narration) {
        this.storyId = storyId;
        this.optionId = optionId;
        this.sequenceNo = sequenceNo;
        this.narration = narration;
    }
}
