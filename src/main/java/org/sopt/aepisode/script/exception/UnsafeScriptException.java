package org.sopt.aepisode.script.exception;

public class UnsafeScriptException extends RuntimeException {

	public UnsafeScriptException() {
		super("아이에게 알맞지 않은 내용으로 판단했습니다.");
	}
}
