package org.sopt.aepisode.global.ai.client;

import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.global.ai.service.AiSwitch;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

@Component
@RequiredArgsConstructor
public class AiClient {

    private final AiSwitch aiSwitch;

    public <T> T call(Supplier<T> action) {
        aiSwitch.checkEnabled();

        return action.get();
    }
}
