package com.typeahead.model;

public record CacheDebugResponse(
        String prefix,
        String cacheKey,
        String responsibleNode,
        boolean hit,
        long ttlRemainingMs
) {}