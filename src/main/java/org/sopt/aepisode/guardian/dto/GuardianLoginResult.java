package org.sopt.aepisode.guardian.dto;

public record GuardianLoginResult(
		Long guardianId,
		boolean isNewUser
) {
}
