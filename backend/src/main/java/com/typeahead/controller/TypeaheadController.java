package com.typeahead.controller;

import com.typeahead.cache.DistributedSuggestionCache;
import com.typeahead.model.CacheDebugResponse;
import com.typeahead.model.HealthResponse;
import com.typeahead.model.SearchRequest;
import com.typeahead.model.SearchResponse;
import com.typeahead.model.SuggestionResponse;
import com.typeahead.repository.QueryRepository;
import com.typeahead.service.MetricsService;
import com.typeahead.service.SearchService;
import com.typeahead.service.SuggestionService;
import com.typeahead.service.TrendingService;
import com.typeahead.util.QueryNormalizer;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TypeaheadController {
    private final SuggestionService suggestionService;
    private final SearchService searchService;
    private final TrendingService trendingService;
    private final DistributedSuggestionCache cache;
    private final MetricsService metrics;
    private final QueryRepository repository;

    public TypeaheadController(SuggestionService suggestionService, SearchService searchService,
                               TrendingService trendingService, DistributedSuggestionCache cache,
                               MetricsService metrics, QueryRepository repository) {
        this.suggestionService = suggestionService;
        this.searchService = searchService;
        this.trendingService = trendingService;
        this.cache = cache;
        this.metrics = metrics;
        this.repository = repository;
    }

    @GetMapping("/suggest")
    public List<SuggestionResponse> suggest(@RequestParam(required = false, defaultValue = "") String q) {
        return suggestionService.suggest(q);
    }

    @PostMapping("/search")
    public SearchResponse search(@Valid @RequestBody SearchRequest request) {
        return searchService.search(request.query());
    }

    @GetMapping("/trending")
    public List<SuggestionResponse> trending() {
        return trendingService.trending();
    }

    @GetMapping("/cache/debug")
    public CacheDebugResponse cacheDebug(@RequestParam(required = false, defaultValue = "") String prefix) {
        String normalized = QueryNormalizer.normalize(prefix);
        String key = suggestionService.cacheKey(normalized);
        var lookup = cache.debug(key);
        return new CacheDebugResponse(normalized, key, lookup.nodeName(), lookup.hit(), lookup.ttlRemainingMs());
    }

    @GetMapping("/metrics")
    public Map<String, Object> metrics() {
        return metrics.snapshot();
    }

    @GetMapping("/health")
    public HealthResponse health() {
        return new HealthResponse("ok", repository.countQueries());
    }
}