package org.sopt.aepisode.story.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.global.exception.ErrorCode;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum StoryErrorCode implements ErrorCode {
    ALREADY_PRODUCING(HttpStatus.CONFLICT, "STORY_409_001", "이미 만들고 있는 동화가 있습니다."),
    SCRIPT_NOT_READY(HttpStatus.CONFLICT, "STORY_409_002", "대본이 아직 준비되지 않았습니다."),
    ALREADY_COMPLETED(HttpStatus.CONFLICT, "STORY_409_005", "이미 동화로 만든 대본입니다.");

    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
