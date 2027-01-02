package org.sopt.aepisode.story.controller;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.sopt.aepisode.auth.config.JwtConfig;
import org.sopt.aepisode.auth.config.SecurityConfig;
import org.sopt.aepisode.auth.service.AuthSessionService;
import org.sopt.aepisode.auth.service.AuthenticatedUserService;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.global.exception.CommonErrorCode;
import org.sopt.aepisode.story.dto.response.GetMyStoriesResponse;
import org.sopt.aepisode.story.dto.response.GetMyStoriesResponse.StoryItem;
import org.sopt.aepisode.story.service.StoryProductionService;
import org.sopt.aepisode.story.service.StoryService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@WebMvcTest(controllers = StoryController.class)
@Import({SecurityConfig.class, JwtConfig.class, AuthenticatedUserService.class})
@ActiveProfiles("test")
class MyStoriesControllerTest {

    private static final String PATH = "/api/v1/stories";
    private static final Long GUARDIAN_ID = 123L;
    private static final GetMyStoriesResponse EMPTY = new GetMyStoriesResponse(List.of(), null, false);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private StoryService storyService;

    @MockitoBean
    private StoryProductionService storyProductionService;

    @MockitoBean
    private AuthSessionService authSessionService;

    @Test
    void 내_동화를_요청하면_로그인한_보호자의_목록을_명세의_형식으로_반환한다() throws Exception {
        when(storyService.getMyStories(GUARDIAN_ID, null, 20)).thenReturn(new GetMyStoriesResponse(
                List.of(new StoryItem(101L, "노란 우산", null, "비 오는 날", true,
                        OffsetDateTime.parse("2026-12-28T15:45:00+09:00"))),
                "next", true));

        mockMvc.perform(get(PATH).with(guardian()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.error").value(nullValue()))
                .andExpect(jsonPath("$.data.stories.length()").value(1))
                .andExpect(jsonPath("$.data.stories[0].storyId").value(101))
                .andExpect(jsonPath("$.data.stories[0].title").value("노란 우산"))
                .andExpect(jsonPath("$.data.stories[0].coverImageUrl").value(nullValue()))
                .andExpect(jsonPath("$.data.stories[0].topic").value("비 오는 날"))
                .andExpect(jsonPath("$.data.stories[0].guideAvailable").value(true))
                .andExpect(jsonPath("$.data.stories[0].createdAt").value("2026-12-28T15:45:00+09:00"))
                .andExpect(jsonPath("$.data.nextCursor").value("next"))
                .andExpect(jsonPath("$.data.hasNext").value(true));
    }

    @Test
    void 만든_동화가_없으면_빈_배열과_null_커서를_반환한다() throws Exception {
        when(storyService.getMyStories(GUARDIAN_ID, null, 20)).thenReturn(EMPTY);

        mockMvc.perform(get(PATH).with(guardian()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.stories").isArray())
                .andExpect(jsonPath("$.data.stories").isEmpty())
                .andExpect(jsonPath("$.data.nextCursor").value(nullValue()))
                .andExpect(jsonPath("$.data.hasNext").value(false));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 50})
    void 허용_범위의_개수와_커서를_보내면_그대로_조회한다(int size) throws Exception {
        when(storyService.getMyStories(GUARDIAN_ID, "cursor", size)).thenReturn(EMPTY);

        mockMvc.perform(get(PATH).param("cursor", "cursor").param("size", String.valueOf(size)).with(guardian()))
                .andExpect(status().isOk());
        verify(storyService).getMyStories(GUARDIAN_ID, "cursor", size);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "51", "abc"})
    void 개수가_잘못되면_조회하지_않고_400을_반환한다(String size) throws Exception {
        mockMvc.perform(get(PATH).param("size", size).with(guardian()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("COMMON_400_002"))
                .andExpect(jsonPath("$.error.message").value("입력값이 올바르지 않습니다."));
        verifyNoInteractions(storyService);
    }

    @Test
    void 커서가_잘못되면_상세_사유_없이_400을_반환한다() throws Exception {
        when(storyService.getMyStories(GUARDIAN_ID, "broken", 20))
                .thenThrow(new BusinessException(CommonErrorCode.INVALID_INPUT));

        mockMvc.perform(get(PATH).param("cursor", "broken").with(guardian()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("COMMON_400_002"))
                .andExpect(jsonPath("$.error.errorMessage").value(nullValue()));
    }

    @Test
    void 인증_없이_요청하면_조회하지_않고_401을_반환한다() throws Exception {
        mockMvc.perform(get(PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("AUTH_401_002"));
        verifyNoInteractions(storyService);
    }

    private RequestPostProcessor guardian() {
        return jwt().jwt(token -> token.subject(GUARDIAN_ID.toString()));
    }
}
