package org.sopt.aepisode.home.controller;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class HomeApiIntegrationTest {

    private static final String PATH = "/api/v1/home";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Long guardianId;

    @BeforeEach
    void setUp() {
        // 로컬 DB에 등록해 둔 추천 동화가 결과에 섞이지 않게 한다. 테스트가 끝나면 롤백된다.
        jdbcTemplate.update("UPDATE story SET hidden_at = now() WHERE kind = 'RECOMMENDED' AND hidden_at IS NULL");
        guardianId = saveGuardian();
    }

    @Test
    void 만든_동화가_없으면_별_1개와_추천_동화_3편을_준다() throws Exception {
        saveRecommendedStory("추천 1", 4);
        saveRecommendedStory("추천 2", 3);
        saveRecommendedStory("추천 3", 2);
        Long newest = saveRecommendedStory("추천 4", 1);

        getHome(guardianId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.starBalance").value(1))
                .andExpect(jsonPath("$.data.hasMyStory").value(false))
                .andExpect(jsonPath("$.data.stories[*].title", contains("추천 4", "추천 3", "추천 2")))
                .andExpect(jsonPath("$.data.stories[*].type", contains("RECOMMENDED", "RECOMMENDED", "RECOMMENDED")))
                .andExpect(jsonPath("$.data.stories[0].storyId").value(newest))
                .andExpect(jsonPath("$.data.stories[0].coverImageUrl").value(nullValue()))
                .andExpect(jsonPath("$.error").value(nullValue()));
    }

    @Test
    void 만든_동화가_3편보다_적으면_내_동화_뒤에_추천_동화를_채운다() throws Exception {
        saveMyStory(guardianId, "내 동화 1", 2);
        saveMyStory(guardianId, "내 동화 2", 1);
        saveRecommendedStory("추천 1", 2);
        saveRecommendedStory("추천 2", 1);

        getHome(guardianId)
                .andExpect(jsonPath("$.data.hasMyStory").value(true))
                .andExpect(jsonPath("$.data.stories[*].title", contains("내 동화 2", "내 동화 1", "추천 2")))
                .andExpect(jsonPath("$.data.stories[*].type", contains("MINE", "MINE", "RECOMMENDED")));
    }

    @Test
    void 만든_동화가_3편보다_많으면_최근_3편만_준다() throws Exception {
        saveMyStory(guardianId, "내 동화 1", 4);
        saveMyStory(guardianId, "내 동화 2", 3);
        saveMyStory(guardianId, "내 동화 3", 2);
        saveMyStory(guardianId, "내 동화 4", 1);
        saveRecommendedStory("추천 1", 1);

        getHome(guardianId)
                .andExpect(jsonPath("$.data.stories[*].title", contains("내 동화 4", "내 동화 3", "내 동화 2")));
    }

    @Test
    void 숨긴_동화만_있으면_첫_방문처럼_추천_동화를_준다() throws Exception {
        Long hidden = saveMyStory(guardianId, "숨긴 동화", 1);
        jdbcTemplate.update("UPDATE story SET hidden_at = now() WHERE id = ?", hidden);
        saveRecommendedStory("추천 1", 1);

        getHome(guardianId)
                .andExpect(jsonPath("$.data.hasMyStory").value(false))
                .andExpect(jsonPath("$.data.stories[*].title", contains("추천 1")));
    }

    @Test
    void 다른_보호자의_동화와_별은_주지_않는다() throws Exception {
        Long other = saveGuardian();
        saveMyStory(other, "다른 보호자의 동화", 1);
        jdbcTemplate.update("""
                INSERT INTO star_entry (guardian_id, entry_type, delta, business_date, event_key, created_at)
                VALUES (?, 'GRANT', 5, current_date, ?, now())
                """, other, UUID.randomUUID().toString());

        getHome(guardianId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.starBalance").value(1))
                .andExpect(jsonPath("$.data.hasMyStory").value(false))
                .andExpect(jsonPath("$.data.stories", hasSize(0)));
    }

    @Test
    void 로그인하지_않으면_401이다() throws Exception {
        mockMvc.perform(get(PATH)).andExpect(status().isUnauthorized());
    }

    private ResultActions getHome(Long guardian) throws Exception {
        return mockMvc.perform(get(PATH).with(jwt().jwt(token -> token.subject(guardian.toString()))));
    }

    private Long saveGuardian() {
        return jdbcTemplate.queryForObject("""
                INSERT INTO guardian (provider, subject, status, created_at, updated_at)
                VALUES ('google', ?, 'ACTIVE', now(), now()) RETURNING id
                """, Long.class, UUID.randomUUID().toString());
    }

    private Long saveMyStory(Long owner, String title, int hoursAgo) {
        Long storyId = jdbcTemplate.queryForObject("""
                INSERT INTO story (owner_id, kind, status, title, topic, button_text, created_at, updated_at)
                VALUES (?, 'PERSONAL', 'COMPLETED', ?, '주제', '버튼', now(), now()) RETURNING id
                """, Long.class, owner, title);
        jdbcTemplate.update("""
                INSERT INTO production (story_id, request_key, status, finished_at, created_at, updated_at)
                VALUES (?, ?, 'COMPLETED', now() - make_interval(hours => ?), now() - interval '1 day', now())
                """, storyId, UUID.randomUUID().toString(), hoursAgo);
        return storyId;
    }

    private Long saveRecommendedStory(String title, int hoursAgo) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO story (kind, status, title, topic, button_text, published_at, created_at, updated_at)
                VALUES ('RECOMMENDED', 'COMPLETED', ?, '주제', '버튼', now() - make_interval(hours => ?), now(), now())
                RETURNING id
                """, Long.class, title, hoursAgo);
    }
}
