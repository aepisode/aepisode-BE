package org.sopt.aepisode.consent.service;

import org.sopt.aepisode.consent.dto.response.GetTermsResponse;
import org.springframework.stereotype.Service;

@Service
public class TermsConsentService {

	public GetTermsResponse getTerms() {
		return GetTermsResponse.current();
	}
}
