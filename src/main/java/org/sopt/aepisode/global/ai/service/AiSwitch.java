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
    // 설정 행이 없으면 꺼진 것으로 본다. 실수로 지워졌을 때 비용이 나가는 쪽보다 안전하다.
    public void checkEnabled() {
        boolean enabled = appSettingRepository.findEnabled(AI_KEY)
                .orElse(false);

        if (!enabled) {
            throw new AiDisabledException();
        }
    }
}
