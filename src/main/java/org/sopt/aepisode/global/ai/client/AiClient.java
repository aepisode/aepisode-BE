package org.sopt.aepisode.global.ai.client;

import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.global.ai.service.AiSwitch;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

@Component
@RequiredArgsConstructor
public class AiClient {

    private final AiSwitch aiSwitch;

    // 대본, 그림, 음성, 내용 확인까지 외부 AI 호출은 모두 이 메서드로만 보낸다.
    public <T> T call(Supplier<T> action) {
        aiSwitch.checkEnabled();

        return action.get();
    }
}
