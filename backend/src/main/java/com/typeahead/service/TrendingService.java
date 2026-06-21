package com.typeahead.service;

import com.typeahead.model.SuggestionResponse;
import com.typeahead.repository.QueryRepository;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class TrendingService {
    private final QueryRepository repository;
    private final SuggestionService suggestionService;
    private final MetricsService metrics;

    public TrendingService(QueryRepository repository, SuggestionService suggestionService, MetricsService metrics) {
        this.repository = repository;
        this.suggestionService = suggestionService;
        this.metrics = metrics;
    }

    public List<SuggestionResponse> trending() {
        metrics.recordDbRead();
        List<SuggestionResponse> recent = repository.findTrendingCandidates(100).stream()
                .map(suggestionService::toSuggestion)
                .sorted(Comparator.comparingDouble(SuggestionResponse::score).reversed()
                        .thenComparing(SuggestionResponse::query))
                .limit(10)
                .toList();
        if (!recent.isEmpty()) {
            return recent;
        }
        return repository.findSuggestionCandidates("", 100).stream()
                .map(suggestionService::toSuggestion)
                .sorted(Comparator.comparingDouble(SuggestionResponse::score).reversed()
                        .thenComparing(SuggestionResponse::query))
                .limit(10)
                .toList();
    }
}