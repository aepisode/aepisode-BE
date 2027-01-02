package org.sopt.aepisode.story.dto.request;

import jakarta.validation.constraints.NotNull;

public record CreateStoryRequest(
        @NotNull(message = "대본 ID를 입력해 주세요.")
        Long scriptId
) {
}
