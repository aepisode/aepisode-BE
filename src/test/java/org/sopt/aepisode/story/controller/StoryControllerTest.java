package org.sopt.aepisode.story.controller;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.sopt.aepisode.auth.config.JwtConfig;
import org.sopt.aepisode.auth.config.SecurityConfig;
import org.sopt.aepisode.auth.service.AuthSessionService;
import org.sopt.aepisode.auth.service.AuthenticatedUserService;
import org.sopt.aepisode.story.dto.response.GetRecommendedStoriesResponse;
import org.sopt.aepisode.story.dto.response.GetRecommendedStoriesResponse.StoryItem;
import org.sopt.aepisode.story.service.StoryProductionService;
import org.sopt.aepisode.story.service.StoryService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = StoryController.class)
@Import({SecurityConfig.class, JwtConfig.class})
@ActiveProfiles("test")
class StoryControllerTest {

    private static final String RECOMMENDED_PATH = "/api/v1/stories/recommended";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private StoryService storyService;

    @MockitoBean
    private StoryProductionService storyProductionService;

    @MockitoBean
    private AuthSessionService authSessionService;

    @MockitoBean
    private AuthenticatedUserService authenticatedUserService;

    @Test
    void 추천_동화를_요청하면_명세의_필드로_목록을_반환한다() throws Exception {
        when(storyService.getRecommendedStories()).thenReturn(new GetRecommendedStoriesResponse(List.of(
                new StoryItem(20L, "노란 우산", "https://example.com/20", "비 오는 날"),
                new StoryItem(3L, "작은 화분", null, "기다리기"))));

        mockMvc.perform(get(RECOMMENDED_PATH).with(jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.error").value(nullValue()))
                .andExpect(jsonPath("$.data.stories.length()").value(2))
                .andExpect(jsonPath("$.data.stories[0].storyId").value(20))
                .andExpect(jsonPath("$.data.stories[0].title").value("노란 우산"))
                .andExpect(jsonPath("$.data.stories[0].coverImageUrl").value("https://example.com/20"))
                .andExpect(jsonPath("$.data.stories[0].topic").value("비 오는 날"))
                .andExpect(jsonPath("$.data.stories[1].storyId").value(3))
                .andExpect(jsonPath("$.data.stories[1].coverImageUrl").value(nullValue()));
    }

    @Test
    void 추천_동화가_없으면_빈_배열을_반환한다() throws Exception {
        when(storyService.getRecommendedStories()).thenReturn(new GetRecommendedStoriesResponse(List.of()));

        mockMvc.perform(get(RECOMMENDED_PATH).with(jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.stories").isArray())
                .andExpect(jsonPath("$.data.stories").isEmpty());
    }

    @Test
    void 인증_없이_요청하면_목록을_조회하지_않고_401을_반환한다() throws Exception {
        mockMvc.perform(get(RECOMMENDED_PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(jsonPath("$.error.code").value("AUTH_401_002"));
        verifyNoInteractions(storyService);
    }
}
