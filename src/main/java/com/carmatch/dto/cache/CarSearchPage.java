package com.carmatch.dto.cache;

import com.carmatch.dto.response.CarSummaryResponse;

import java.util.List;

/** One page of search results as stored in the cache. A PageImpl cannot be read back from JSON. */
public record CarSearchPage(List<CarSummaryResponse> items, long total) {
}
