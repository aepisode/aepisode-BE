package org.sopt.aepisode.auth.exception;

import org.sopt.aepisode.global.exception.BusinessException;

public class RefreshTokenReuseException extends BusinessException {

	public RefreshTokenReuseException() {
		super(AuthErrorCode.INVALID_REFRESH_TOKEN);
	}
}
