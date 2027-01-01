package org.sopt.aepisode.story.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
@Table(name = "production")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Production extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long storyId;

    private Instant finishedAt;
}
