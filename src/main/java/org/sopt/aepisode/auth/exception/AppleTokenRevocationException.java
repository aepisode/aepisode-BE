package org.sopt.aepisode.auth.exception;

import lombok.Getter;
import org.sopt.aepisode.global.exception.BusinessException;

@Getter
public class AppleTokenRevocationException extends BusinessException {

	private final boolean retryable;

	public AppleTokenRevocationException(boolean retryable) {
		super(AuthErrorCode.SOCIAL_LOGIN_SERVER_ERROR);
		this.retryable = retryable;
	}
}
