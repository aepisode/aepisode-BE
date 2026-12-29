package org.sopt.aepisode.auth.service;

import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;

@Service
public class AuthenticatedUserService {

	public Long getCurrentUserId() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (!(authentication instanceof JwtAuthenticationToken jwtAuthentication)
				|| !jwtAuthentication.isAuthenticated()) {
			throw new BusinessException(AuthErrorCode.AUTHENTICATION_REQUIRED);
		}

		String subject = jwtAuthentication.getToken().getSubject();
		try {
			Long userId = Long.valueOf(subject);
			if (!userId.toString().equals(subject)) {
				throw new BusinessException(AuthErrorCode.AUTHENTICATION_REQUIRED);
			}
			return userId;
		} catch (NumberFormatException exception) {
			throw new BusinessException(AuthErrorCode.AUTHENTICATION_REQUIRED);
		}
	}
}
