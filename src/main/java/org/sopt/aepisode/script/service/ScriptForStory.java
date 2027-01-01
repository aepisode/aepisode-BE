package org.sopt.aepisode.script.service;

import org.sopt.aepisode.script.domain.Script;
import org.sopt.aepisode.script.domain.ScriptContent;
import org.sopt.aepisode.script.domain.ScriptStatus;

// content는 완성된 대본에만 있다.
public record ScriptForStory(boolean ready, ScriptContent content) {

	static ScriptForStory from(Script script) {
		return new ScriptForStory(script.getStatus() == ScriptStatus.READY, script.getContent());
	}
}
