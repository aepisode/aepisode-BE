package org.sopt.aepisode.global.ai.exception;

import org.sopt.aepisode.global.exception.BusinessException;

public class AiDisabledException extends BusinessException {

    public AiDisabledException() {
        super(AiErrorCode.AI_DISABLED);
    }
}
