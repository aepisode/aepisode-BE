package org.sopt.aepisode.script.dto;

import org.sopt.aepisode.script.domain.ScriptStatus;

public record CreateScriptResponse(Long scriptId, ScriptStatus status) {

	// 같은 요청이 다시 와서 이미 완성된 대본이어도 명세대로 GENERATING을 준다. 실제 상태는 대본 조회로 확인한다.
	public static CreateScriptResponse accepted(Long scriptId) {
		return new CreateScriptResponse(scriptId, ScriptStatus.GENERATING);
	}
}
