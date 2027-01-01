package org.sopt.aepisode.story.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.sopt.aepisode.global.config.JpaAuditingConfig;
import org.sopt.aepisode.story.domain.Story;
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
class StoryRepositoryTest {

    private static final Instant NOW = Instant.parse("2027-01-01T00:00:00Z");
    private static final Instant YESTERDAY = NOW.minusSeconds(86_400);
    private static final Limit LIMIT = Limit.of(10);

    @Autowired
    private StoryRepository repository;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void hideExistingRecommendedStories() {
        // 로컬 DB에 등록해 둔 추천 동화가 결과에 섞이지 않게 한다. 테스트가 끝나면 롤백된다.
        jdbc.update("UPDATE story SET hidden_at = now() WHERE kind = 'RECOMMENDED' AND hidden_at IS NULL");
    }

    @Test
    void 추천_동화를_조회하면_게시_시각_최신순으로_반환한다() {
        long oldest = insertRecommended(NOW.minusSeconds(300));
        long newest = insertRecommended(NOW.minusSeconds(100));
        long middle = insertRecommended(NOW.minusSeconds(200));

        assertThat(findIds()).containsExactly(newest, middle, oldest);
    }

    @Test
    void 게시_시각이_같으면_ID가_큰_동화를_먼저_반환한다() {
        long first = insertRecommended(YESTERDAY);
        long second = insertRecommended(YESTERDAY);

        assertThat(findIds()).containsExactly(second, first);
    }

    @Test
    void 추천_동화가_11편이면_최신_10편만_반환한다() {
        List<Long> newestFirst = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            newestFirst.add(insertRecommended(NOW.minusSeconds(i)));
        }

        assertThat(findIds()).containsExactlyElementsOf(newestFirst.subList(0, 10));
    }

    @Test
    void 추천_동화가_없으면_빈_목록을_반환한다() {
        assertThat(findIds()).isEmpty();
    }

    @Test
    void 개인_동화는_목록에서_제외한다() {
        insertPersonal(insertGuardian(), YESTERDAY);
        long recommended = insertRecommended(YESTERDAY);

        assertThat(findIds()).containsExactly(recommended);
    }

    @Test
    void 숨긴_동화는_목록에서_제외한다() {
        long hidden = insertRecommended(YESTERDAY);
        jdbc.update("UPDATE story SET hidden_at = now() WHERE id = ?", hidden);
        long visible = insertRecommended(YESTERDAY);

        assertThat(findIds()).containsExactly(visible);
    }

    @Test
    void 게시_시각이_없으면_목록에서_제외한다() {
        insertRecommended(null);
        long published = insertRecommended(YESTERDAY);

        assertThat(findIds()).containsExactly(published);
    }

    @Test
    void 게시_시각이_미래이면_목록에서_제외하고_게시_시각이_되면_포함한다() {
        insertRecommended(NOW.plusSeconds(1));
        long publishedNow = insertRecommended(NOW);

        assertThat(findIds()).containsExactly(publishedNow);
    }

    @ParameterizedTest
    @EnumSource(value = StoryStatus.class, names = "COMPLETED", mode = EnumSource.Mode.EXCLUDE)
    void 완료되지_않은_추천_동화는_목록에서_제외한다(StoryStatus status) {
        insertRecommended(status, YESTERDAY);

        assertThat(findIds()).isEmpty();
    }

    @Test
    void 추천_동화를_조회하면_제목과_주제와_표지_키를_읽을_수_있다() {
        insertRecommended(YESTERDAY);

        Story story = repository.findPublishedRecommendedStories(NOW, LIMIT).getFirst();

        assertThat(story.getTitle()).isEqualTo("테스트 제목");
        assertThat(story.getTopic()).isEqualTo("테스트 주제");
        assertThat(story.getCoverKey()).isEqualTo("uploads/test/cover.webp");
    }

    private List<Long> findIds() {
        return repository.findPublishedRecommendedStories(NOW, LIMIT).stream().map(Story::getId).toList();
    }

    private long insertRecommended(Instant publishedAt) {
        return insertRecommended(StoryStatus.COMPLETED, publishedAt);
    }

    private long insertRecommended(StoryStatus status, Instant publishedAt) {
        return insertStory(null, "RECOMMENDED", status, publishedAt);
    }

    private void insertPersonal(long ownerId, Instant publishedAt) {
        insertStory(ownerId, "PERSONAL", StoryStatus.COMPLETED, publishedAt);
    }

    private long insertStory(Long ownerId, String kind, StoryStatus status, Instant publishedAt) {
        return jdbc.queryForObject("""
				INSERT INTO story (owner_id, kind, status, title, topic, button_text, cover_key,
					published_at, created_at, updated_at)
				VALUES (?, ?, ?, '테스트 제목', '테스트 주제', '버튼', 'uploads/test/cover.webp', ?, now(), now())
				RETURNING id""", Long.class,
                ownerId, kind, status.name(), publishedAt == null ? null : Timestamp.from(publishedAt));
    }

    private long insertGuardian() {
        return jdbc.queryForObject("""
				INSERT INTO guardian (provider, subject, status, created_at, updated_at)
				VALUES ('GOOGLE', 'story-repository-test', 'ACTIVE', now(), now()) RETURNING id""", Long.class);
    }
}
