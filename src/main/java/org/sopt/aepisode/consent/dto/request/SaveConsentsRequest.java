package org.sopt.aepisode.consent.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record SaveConsentsRequest(
		@NotEmpty(message = "약관별 동의 목록을 입력해 주세요.")
		List<@Valid @NotNull(message = "약관별 동의 내용을 입력해 주세요.") Agreement> agreements
) {

	public record Agreement(
			@NotNull(message = "약관 ID를 입력해 주세요.")
			Long termsId,

			@NotNull(message = "동의 여부를 입력해 주세요.")
			Boolean agreed
	) {
	}
}
