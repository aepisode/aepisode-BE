package org.sopt.aepisode.viewing.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sopt.aepisode.global.config.JpaAuditingConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
@Import(JpaAuditingConfig.class)
@ActiveProfiles("test")
class ViewingRepositoryTest {

    @Autowired
    private ViewingRepository repository;

    @Autowired
    private JdbcTemplate jdbc;

    private long guardianId;
    private long childId;

    @BeforeEach
    void setUp() {
        guardianId = insertGuardian();
        childId = insertChild(guardianId);
    }

    @Test
    void 감상_기록이_있는_동화의_ID만_반환한다() {
        long viewed = insertStory();
        long notViewed = insertStory();
        insertViewing(viewed, true);

        assertThat(repository.findViewedStoryIds(List.of(viewed, notViewed))).containsExactly(viewed);
    }

    @Test
    void 같은_동화를_여러_번_봤으면_ID를_한_번만_반환한다() {
        long viewed = insertStory();
        insertViewing(viewed, true);
        insertViewing(viewed, true);

        assertThat(repository.findViewedStoryIds(List.of(viewed))).containsExactly(viewed);
    }

    @Test
    void 결말을_끝까지_보지_않은_기록도_포함한다() {
        long leftEarly = insertStory();
        insertViewing(leftEarly, false);

        assertThat(repository.findViewedStoryIds(List.of(leftEarly))).containsExactly(leftEarly);
    }

    @Test
    void 요청하지_않은_동화의_기록은_반환하지_않는다() {
        long requested = insertStory();
        insertViewing(insertStory(), true);

        assertThat(repository.findViewedStoryIds(List.of(requested))).isEmpty();
    }

    private long insertGuardian() {
        return insert("""
                INSERT INTO guardian (provider, subject, status, created_at, updated_at)
                VALUES ('GOOGLE', ?, 'ACTIVE', now(), now()) RETURNING id""", UUID.randomUUID().toString());
    }

    private long insertChild(long guardianId) {
        return insert("""
                INSERT INTO child (guardian_id, nickname, birth_year, birth_month, gender, created_at, updated_at)
                VALUES (?, '테스트', 2021, 1, 'FEMALE', now(), now()) RETURNING id""", guardianId);
    }

    private long insertStory() {
        return insert("""
                INSERT INTO story (owner_id, kind, status, title, topic, button_text, created_at, updated_at)
                VALUES (?, 'PERSONAL', 'COMPLETED', '제목', '주제', '버튼', now(), now()) RETURNING id""", guardianId);
    }

    private void insertViewing(long storyId, boolean completed) {
        long optionId = insert("""
                INSERT INTO story_option (story_id, option_no, action_text, is_desirable, created_at, updated_at)
                VALUES (?, 1, '행동', TRUE, now(), now())
                ON CONFLICT (story_id, option_no) DO UPDATE SET updated_at = now() RETURNING id""", storyId);
        insert("""
                INSERT INTO viewing (child_id, story_id, first_option_id, request_key, chosen_at, completed_at,
                    created_at, updated_at)
                VALUES (?, ?, ?, ?, now(), CASE WHEN ? THEN now() END, now(), now()) RETURNING id""",
                childId, storyId, optionId, UUID.randomUUID().toString(), completed);
    }

    private long insert(String sql, Object... arguments) {
        return jdbc.queryForObject(sql, Long.class, arguments);
    }
}
