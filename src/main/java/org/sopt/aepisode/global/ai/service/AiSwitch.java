package org.sopt.aepisode.global.ai.service;

import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.global.ai.exception.AiDisabledException;
import org.sopt.aepisode.global.ai.repository.AppSettingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AiSwitch {

    private static final String AI_KEY = "AI_GENERATION_ENABLED";

    private final AppSettingRepository appSettingRepository;

    @Transactional(readOnly = true)
    public void checkEnabled() {
        boolean enabled = appSettingRepository.findEnabled(AI_KEY)
                .orElse(false);

        if (!enabled) {
            throw new AiDisabledException();
        }
    }
}
