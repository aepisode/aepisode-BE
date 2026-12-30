package org.sopt.aepisode.global.ai.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.global.exception.ErrorCode;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum AiErrorCode implements ErrorCode {

    AI_DISABLED(HttpStatus.SERVICE_UNAVAILABLE, "AI_503_001",
            "지금은 동화를 만들 수 없습니다. 잠시 후 다시 시도해 주세요.");

    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
