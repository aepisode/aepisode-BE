package org.sopt.aepisode.script.service;

import org.sopt.aepisode.script.domain.ScriptContent;

public interface ScriptWriter {

	// 고민으로 대본 초안을 쓴다.
	String write(ScriptPrompt prompt);

	// 초안을 검수해서 고친 대본을 돌려준다. 형식이 틀리면 예외를 던진다.
	ScriptContent review(ScriptPrompt prompt, String draft);
}
