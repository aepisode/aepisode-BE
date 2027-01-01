package org.sopt.aepisode.consent.dto.response;

public record SaveConsentsResponse(
		String onboardingStep
) {

	public static SaveConsentsResponse saved() {
		return new SaveConsentsResponse("GUARDIAN_EMAIL");
	}
}
