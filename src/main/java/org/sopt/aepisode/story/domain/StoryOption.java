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

@Entity
@Table(name = "story_option")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StoryOption extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long storyId;

    @Column(nullable = false, updatable = false)
    private int optionNo;

    @Column(nullable = false, updatable = false, columnDefinition = "TEXT")
    private String actionText;

    @Column(name = "is_desirable", nullable = false, updatable = false)
    private boolean desirable;

    @Column(updatable = false, columnDefinition = "TEXT")
    private String guideQuestion;

    @Column(updatable = false, columnDefinition = "TEXT")
    private String guideActivity;

    public StoryOption(
            Long storyId, int optionNo, String actionText, boolean desirable, String guideQuestion, String guideActivity) {
        this.storyId = storyId;
        this.optionNo = optionNo;
        this.actionText = actionText;
        this.desirable = desirable;
        this.guideQuestion = guideQuestion;
        this.guideActivity = guideActivity;
    }
}
