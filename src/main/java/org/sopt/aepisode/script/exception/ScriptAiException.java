package org.sopt.aepisode.script.exception;

import lombok.Getter;

// 메시지에 고민이나 대본 내용을 넣지 않는다. 로그에 그대로 남을 수 있다.
@Getter
public class ScriptAiException extends RuntimeException {

	private final boolean retryable;

	public ScriptAiException(String message, boolean retryable) {
		super(message);
		this.retryable = retryable;
	}
}
