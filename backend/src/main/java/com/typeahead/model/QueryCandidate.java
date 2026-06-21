package com.typeahead.model;

import java.time.Instant;

public record QueryCandidate(
        String queryNorm,
        String displayQuery,
        long totalCount,
        double recentScore,
        Instant lastSearchedAt
) {}