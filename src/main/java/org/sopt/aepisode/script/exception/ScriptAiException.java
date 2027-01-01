package org.sopt.aepisode.script.exception;

import java.time.Duration;
import lombok.Getter;

// 메시지에 고민이나 대본 내용을 넣지 않는다. 로그에 그대로 남을 수 있다.
@Getter
public class ScriptAiException extends RuntimeException {

	private final boolean retryable;
	// 다시 부르기 전에 기다릴 시간
	private final Duration retryDelay;

	public ScriptAiException(String message, boolean retryable) {
		this(message, retryable, Duration.ZERO);
	}

	public ScriptAiException(String message, boolean retryable, Duration retryDelay) {
		super(message);
		this.retryable = retryable;
		this.retryDelay = retryDelay;
	}
}
