package org.sopt.aepisode.auth.service;

import org.sopt.aepisode.auth.domain.SocialProvider;
import org.sopt.aepisode.auth.domain.VerifiedSocialUser;

public interface SocialTokenVerifier {

	SocialProvider provider();

	VerifiedSocialUser verify(String idToken);
}
