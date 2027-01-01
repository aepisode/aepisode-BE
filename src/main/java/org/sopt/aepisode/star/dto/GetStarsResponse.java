package org.sopt.aepisode.star.dto;

import java.time.OffsetDateTime;

public record GetStarsResponse(
		long balance,
		OffsetDateTime nextRefillAt
) {
}
