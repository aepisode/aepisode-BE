package org.sopt.aepisode.story.dto.response;

import org.junit.jupiter.api.Test;
import org.sopt.aepisode.global.response.BaseResponse;
import org.sopt.aepisode.story.dto.response.GetRecommendedStoriesResponse.StoryItem;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GetRecommendedStoriesResponseTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void 추천_동화의_응답_필드와_목록_순서를_유지한다() {
        var response = new GetRecommendedStoriesResponse(List.of(
                new StoryItem(20L, "노란 우산", "https://example.com/covers/20.webp", "비 오는 날"),
                new StoryItem(3L, "작은 화분", null, "기다리기")
        ));

        JsonNode json = jsonMapper.valueToTree(BaseResponse.success(response));
        JsonNode stories = json.get("data").get("stories");

        assertThat(json.get("success").asBoolean()).isTrue();
        assertThat(json.get("error").isNull()).isTrue();
        assertThat(stories.isArray()).isTrue();
        assertThat(stories.size()).isEqualTo(2);

        JsonNode first = stories.get(0);
        assertThat(first.get("storyId").asLong()).isEqualTo(20L);
        assertThat(first.get("title").asString()).isEqualTo("노란 우산");
        assertThat(first.get("coverImageUrl").asString())
                .isEqualTo("https://example.com/covers/20.webp");
        assertThat(first.get("topic").asString()).isEqualTo("비 오는 날");

        JsonNode second = stories.get(1);
        assertThat(second.get("storyId").asLong()).isEqualTo(3L);
        assertThat(second.has("coverImageUrl")).isTrue();
        assertThat(second.get("coverImageUrl").isNull()).isTrue();
    }
}
