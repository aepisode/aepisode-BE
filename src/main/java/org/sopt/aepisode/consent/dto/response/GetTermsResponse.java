package org.sopt.aepisode.consent.dto.response;

import java.util.Arrays;
import java.util.List;
import org.sopt.aepisode.consent.domain.Terms;

public record GetTermsResponse(
		List<Item> terms
) {

	public static GetTermsResponse current() {
		return new GetTermsResponse(Arrays.stream(Terms.values()).map(Item::from).toList());
	}

	public record Item(
			long termsId,
			String type,
			String title,
			String version,
			boolean required,
			String detailUrl
	) {

		private static Item from(Terms terms) {
			return new Item(terms.getId(), terms.name(), terms.getTitle(), terms.getVersion(), terms.isRequired(),
					terms.getDetailUrl());
		}
	}
}
