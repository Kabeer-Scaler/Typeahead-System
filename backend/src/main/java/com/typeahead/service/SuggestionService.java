package com.typeahead.service;

import com.typeahead.cache.DistributedSuggestionCache;
import com.typeahead.model.CacheLookup;
import com.typeahead.model.QueryCandidate;
import com.typeahead.model.SuggestionResponse;
import com.typeahead.repository.QueryRepository;
import com.typeahead.util.QueryNormalizer;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class SuggestionService {
    private static final int MAX_RESULTS = 10;
    private static final int CANDIDATE_LIMIT = 80;
    private final QueryRepository repository;
    private final DistributedSuggestionCache cache;
    private final MetricsService metrics;

    public SuggestionService(QueryRepository repository, DistributedSuggestionCache cache, MetricsService metrics) {
        this.repository = repository;
        this.cache = cache;
        this.metrics = metrics;
    }

    public List<SuggestionResponse> suggest(String rawPrefix) {
        long start = System.nanoTime();
        try {
            String prefix = QueryNormalizer.normalize(rawPrefix);
            if (prefix.isBlank()) {
                return List.of();
            }
            String cacheKey = cacheKey(prefix);
            CacheLookup<List<SuggestionResponse>> lookup = cache.get(cacheKey);
            if (lookup.hit()) {
                metrics.recordCacheHit();
                return lookup.value();
            }
            metrics.recordCacheMiss();
            metrics.recordDbRead();
            List<SuggestionResponse> suggestions = repository.findSuggestionCandidates(prefix, CANDIDATE_LIMIT).stream()
                    .map(this::toSuggestion)
                    .sorted(Comparator.comparingDouble(SuggestionResponse::score).reversed()
                            .thenComparing(SuggestionResponse::query))
                    .limit(MAX_RESULTS)
                    .toList();
            cache.put(cacheKey, suggestions);
            return suggestions;
        } finally {
            long ms = Duration.ofNanos(System.nanoTime() - start).toMillis();
            metrics.recordSuggestLatency(ms);
        }
    }

    public String cacheKey(String normalizedPrefix) {
        return "suggest:" + normalizedPrefix;
    }

    public SuggestionResponse toSuggestion(QueryCandidate candidate) {
        double score = Math.log(candidate.totalCount() + 1.0) + effectiveRecentScore(candidate);
        return new SuggestionResponse(candidate.displayQuery(), candidate.totalCount(), round(score));
    }

    private double effectiveRecentScore(QueryCandidate candidate) {
        if (candidate.lastSearchedAt() == null || candidate.recentScore() <= 0) {
            return 0;
        }
        double ageMinutes = Math.max(0, Duration.between(candidate.lastSearchedAt(), Instant.now()).toMinutes());
        double halfLifeMinutes = 60.0;
        return candidate.recentScore() * Math.pow(0.5, ageMinutes / halfLifeMinutes);
    }

    private double round(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }
}