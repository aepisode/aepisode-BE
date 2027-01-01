package org.sopt.aepisode.story.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.sopt.aepisode.global.config.JpaAuditingConfig;
import org.sopt.aepisode.story.domain.StoryStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Limit;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
@Import(JpaAuditingConfig.class)
@ActiveProfiles("test")
class CompletedStoryQueryTest {

    private static final Instant BASE_TIME = Instant.parse("2027-01-01T00:00:00Z");
    private static final Limit LIMIT = Limit.of(20);

    @Autowired
    private StoryRepository repository;

    @Autowired
    private JdbcTemplate jdbc;

    private long ownerId;

    @BeforeEach
    void setUp() {
        ownerId = insertGuardian();
    }

    @Test
    void 내_동화를_조회하면_완성_시각_최신순으로_반환한다() {
        long oldest = insertCompleted(BASE_TIME.plusSeconds(1));
        long newest = insertCompleted(BASE_TIME.plusSeconds(3));
        long middle = insertCompleted(BASE_TIME.plusSeconds(2));

        assertThat(findIds()).containsExactly(newest, middle, oldest);
    }

    @Test
    void 완성_시각이_같으면_ID가_큰_동화를_먼저_반환한다() {
        long first = insertCompleted(BASE_TIME);
        long second = insertCompleted(BASE_TIME);

        assertThat(findIds()).containsExactly(second, first);
    }

    @Test
    void 실패한_동화를_다시_완성하면_마지막_제작이_끝난_시각으로_한_번만_반환한다() {
        long remade = insertStory(ownerId, "PERSONAL", StoryStatus.COMPLETED);
        insertProduction(remade, "FAILED", BASE_TIME.plusSeconds(1));
        long other = insertCompleted(BASE_TIME.plusSeconds(2));
        insertProduction(remade, "COMPLETED", BASE_TIME.plusSeconds(3));

        List<CompletedStory> stories = repository.findCompletedStories(ownerId, LIMIT);

        assertThat(stories).extracting(CompletedStory::storyId).containsExactly(remade, other);
        assertThat(stories.getFirst().completedAt()).isEqualTo(BASE_TIME.plusSeconds(3));
    }

    @Test
    void 다른_보호자의_동화는_목록에서_제외한다() {
        long otherOwnerId = insertGuardian();
        insertProduction(insertStory(otherOwnerId, "PERSONAL", StoryStatus.COMPLETED), "COMPLETED", BASE_TIME);
        long mine = insertCompleted(BASE_TIME);

        assertThat(findIds()).containsExactly(mine);
        assertThat(findIdsAfter(BASE_TIME.plusSeconds(1), Long.MAX_VALUE)).containsExactly(mine);
    }

    @Test
    void 추천_동화는_목록에서_제외한다() {
        insertProduction(insertStory(null, "RECOMMENDED", StoryStatus.COMPLETED), "COMPLETED", BASE_TIME);

        assertThat(findIds()).isEmpty();
    }

    @Test
    void 숨긴_동화는_모든_페이지에서_제외한다() {
        long hidden = insertCompleted(BASE_TIME);
        jdbc.update("UPDATE story SET hidden_at = now() WHERE id = ?", hidden);

        assertThat(findIds()).isEmpty();
        assertThat(findIdsAfter(BASE_TIME.plusSeconds(1), Long.MAX_VALUE)).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = StoryStatus.class, names = "COMPLETED", mode = EnumSource.Mode.EXCLUDE)
    void 완성되지_않은_동화는_모든_페이지에서_제외한다(StoryStatus status) {
        insertProduction(insertStory(ownerId, "PERSONAL", status), status.name(), BASE_TIME);

        assertThat(findIds()).isEmpty();
        assertThat(findIdsAfter(BASE_TIME.plusSeconds(1), Long.MAX_VALUE)).isEmpty();
    }

    @Test
    void 완성_시각이_같은_동화가_페이지_경계에_걸려도_중복과_누락_없이_조회한다() {
        List<Long> newestFirst = new ArrayList<>();
        newestFirst.addFirst(insertCompleted(BASE_TIME));
        newestFirst.addFirst(insertCompleted(BASE_TIME.plus(1, ChronoUnit.MICROS)));
        newestFirst.addFirst(insertCompleted(BASE_TIME.plus(1, ChronoUnit.MICROS)));
        newestFirst.addFirst(insertCompleted(BASE_TIME.plus(1, ChronoUnit.MICROS)));
        newestFirst.addFirst(insertCompleted(BASE_TIME.plus(2, ChronoUnit.MICROS)));

        List<Long> collected = new ArrayList<>();
        List<CompletedStory> page = repository.findCompletedStories(ownerId, Limit.of(2));
        while (!page.isEmpty()) {
            page.forEach(story -> collected.add(story.storyId()));
            CompletedStory last = page.getLast();
            page = repository.findCompletedStoriesAfter(ownerId, last.completedAt(), last.storyId(), Limit.of(2));
        }

        assertThat(collected).containsExactlyElementsOf(newestFirst);
    }

    @Test
    void 내_동화를_조회하면_제목과_주제와_표지_키를_반환한다() {
        long storyId = insertCompleted(BASE_TIME);

        assertThat(repository.findCompletedStories(ownerId, LIMIT)).containsExactly(
                new CompletedStory(storyId, "테스트 제목", "테스트 주제", "uploads/test/cover.webp", BASE_TIME));
    }

    private List<Long> findIds() {
        return repository.findCompletedStories(ownerId, LIMIT).stream().map(CompletedStory::storyId).toList();
    }

    private List<Long> findIdsAfter(Instant completedAt, long storyId) {
        return repository.findCompletedStoriesAfter(ownerId, completedAt, storyId, LIMIT).stream()
                .map(CompletedStory::storyId)
                .toList();
    }

    private long insertCompleted(Instant finishedAt) {
        long storyId = insertStory(ownerId, "PERSONAL", StoryStatus.COMPLETED);
        insertProduction(storyId, "COMPLETED", finishedAt);
        return storyId;
    }

    private long insertStory(Long ownerId, String kind, StoryStatus status) {
        return jdbc.queryForObject("""
                INSERT INTO story (owner_id, kind, status, title, topic, button_text, cover_key, created_at, updated_at)
                VALUES (?, ?, ?, '테스트 제목', '테스트 주제', '버튼', 'uploads/test/cover.webp', now(), now())
                RETURNING id""", Long.class, ownerId, kind, status.name());
    }

    private void insertProduction(long storyId, String status, Instant finishedAt) {
        Timestamp finished = Timestamp.from(finishedAt);
        jdbc.update("""
                INSERT INTO production (story_id, request_key, status, finished_at, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?)""",
                storyId, UUID.randomUUID().toString(), status, finished, finished, finished);
    }

    private long insertGuardian() {
        return jdbc.queryForObject("""
                INSERT INTO guardian (provider, subject, status, created_at, updated_at)
                VALUES ('GOOGLE', ?, 'ACTIVE', now(), now()) RETURNING id""",
                Long.class, UUID.randomUUID().toString());
    }
}
