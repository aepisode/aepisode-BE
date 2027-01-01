package org.sopt.aepisode.script.service;

import org.sopt.aepisode.script.domain.ScriptContent;

public interface ContentSafetyChecker {

	boolean isSafeWorry(String worry);

	boolean isSafeScript(ScriptContent content);
}
