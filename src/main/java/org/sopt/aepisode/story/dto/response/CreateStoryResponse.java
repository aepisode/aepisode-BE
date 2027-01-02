package org.sopt.aepisode.story.dto.response;

import org.sopt.aepisode.story.domain.StoryStatus;

public record CreateStoryResponse(Long storyId, StoryStatus status, long starBalance) {

    // 같은 요청이 다시 왔을 때 이미 끝난 동화여도 명세대로 PROCESSING을 준다. 실제 상태는 제작 상태 조회로 확인한다.
    public static CreateStoryResponse accepted(Long storyId, long starBalance) {
        return new CreateStoryResponse(storyId, StoryStatus.PROCESSING, starBalance);
    }
}
