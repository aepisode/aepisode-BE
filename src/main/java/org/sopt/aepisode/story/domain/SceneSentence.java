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

// speaker는 대본의 인물 id다. 음성을 만들 때 어떤 목소리를 쓸지 대본에서 찾을 수 있다.
@Entity
@Table(name = "scene_sentence")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SceneSentence extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long sceneId;

    @Column(nullable = false, updatable = false)
    private int sentenceNo;

    @Column(nullable = false, updatable = false, columnDefinition = "TEXT")
    private String speaker;

    @Column(nullable = false, updatable = false, columnDefinition = "TEXT")
    private String subtitle;

    public SceneSentence(
            Long sceneId, int sentenceNo, String speaker, String subtitle) {
        this.sceneId = sceneId;
        this.sentenceNo = sentenceNo;
        this.speaker = speaker;
        this.subtitle = subtitle;
    }
}
