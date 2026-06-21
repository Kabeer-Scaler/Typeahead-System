package com.typeahead.service;

import com.typeahead.cache.DistributedSuggestionCache;
import com.typeahead.model.PendingBatchItem;
import com.typeahead.util.QueryNormalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import com.typeahead.config.AppProperties;
import com.typeahead.repository.QueryRepository;

@Service
public class BatchWriteService {
    private final QueryRepository repository;
    private final DistributedSuggestionCache cache;
    private final MetricsService metrics;
    private final AppProperties properties;
    private final Object lock = new Object();
    private Map<String, MutablePending> buffer = new ConcurrentHashMap<>();
    private long bufferedEvents = 0;

    public BatchWriteService(QueryRepository repository, DistributedSuggestionCache cache,
                             MetricsService metrics, AppProperties properties) {
        this.repository = repository;
        this.cache = cache;
        this.metrics = metrics;
        this.properties = properties;
    }

    public void enqueue(String query) {
        String queryNorm = QueryNormalizer.normalize(query);
        if (queryNorm.isBlank()) {
            return;
        }
        String display = QueryNormalizer.display(query);
        metrics.recordSearchEvent();
        boolean shouldFlush;
        synchronized (lock) {
            buffer.computeIfAbsent(queryNorm, key -> new MutablePending(display)).increment();
            bufferedEvents++;
            shouldFlush = bufferedEvents >= properties.getBatch().getMaxEvents();
        }
        if (shouldFlush) {
            flush();
        }
    }

    @Scheduled(fixedDelayString = "${app.batch.flush-interval-ms:5000}")
    public void scheduledFlush() {
        flush();
    }

    public void flush() {
        Map<String, MutablePending> snapshot;
        long rawEvents;
        synchronized (lock) {
            if (bufferedEvents == 0) {
                return;
            }
            snapshot = buffer;
            rawEvents = bufferedEvents;
            buffer = new ConcurrentHashMap<>();
            bufferedEvents = 0;
        }
        List<PendingBatchItem> items = new ArrayList<>();
        for (Map.Entry<String, MutablePending> entry : snapshot.entrySet()) {
            long count = entry.getValue().count.get();
            if (count > 0) {
                items.add(new PendingBatchItem(entry.getKey(), entry.getValue().displayQuery, count));
            }
        }
        if (items.isEmpty()) {
            return;
        }
        int written = repository.upsertBatch(items, properties.getTrending().getDecayFactor());
        metrics.recordBatchFlush(rawEvents, written);
        for (PendingBatchItem item : items) {
            cache.invalidatePrefixes(item.queryNorm());
        }
    }

    private static class MutablePending {
        private final String displayQuery;
        private final AtomicLong count = new AtomicLong();

        MutablePending(String displayQuery) {
            this.displayQuery = displayQuery;
        }

        void increment() {
            count.incrementAndGet();
        }
    }
}