package org.sopt.aepisode.auth.service;

import org.sopt.aepisode.auth.domain.SocialProvider;
import org.sopt.aepisode.auth.domain.VerifiedSocialUser;

public interface SocialTokenVerifier {

	SocialProvider provider();

	// ID Token의 서명과 클레임을 검증하고 nonce 클레임이 서버에서 검증한 기대 값과 일치해야 성공한다.
	VerifiedSocialUser verify(String idToken, String expectedNonce);
}
