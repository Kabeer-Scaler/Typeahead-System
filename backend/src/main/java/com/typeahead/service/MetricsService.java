package com.typeahead.service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.LongAdder;
import org.springframework.stereotype.Service;

@Service
public class MetricsService {
    private static final int MAX_LATENCY_SAMPLES = 2_000;
    private final LongAdder suggestRequests = new LongAdder();
    private final LongAdder cacheHits = new LongAdder();
    private final LongAdder cacheMisses = new LongAdder();
    private final LongAdder dbReads = new LongAdder();
    private final LongAdder rawSearchEvents = new LongAdder();
    private final LongAdder dbWriteRows = new LongAdder();
    private final LongAdder batchFlushes = new LongAdder();
    private final ConcurrentLinkedDeque<Long> suggestionLatenciesMs = new ConcurrentLinkedDeque<>();

    public void recordSuggestLatency(long ms) {
        suggestRequests.increment();
        suggestionLatenciesMs.addLast(ms);
        while (suggestionLatenciesMs.size() > MAX_LATENCY_SAMPLES) {
            suggestionLatenciesMs.pollFirst();
        }
    }

    public void recordCacheHit() { cacheHits.increment(); }
    public void recordCacheMiss() { cacheMisses.increment(); }
    public void recordDbRead() { dbReads.increment(); }
    public void recordSearchEvent() { rawSearchEvents.increment(); }

    public void recordBatchFlush(long rawEvents, long uniqueWrites) {
        batchFlushes.increment();
        dbWriteRows.add(uniqueWrites);
    }

    public Map<String, Object> snapshot() {
        long hits = cacheHits.sum();
        long misses = cacheMisses.sum();
        long cacheTotal = hits + misses;
        long raw = rawSearchEvents.sum();
        long writes = dbWriteRows.sum();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("suggestRequests", suggestRequests.sum());
        data.put("cacheHits", hits);
        data.put("cacheMisses", misses);
        data.put("cacheHitRate", cacheTotal == 0 ? 0 : round((double) hits / cacheTotal));
        data.put("dbReads", dbReads.sum());
        data.put("rawSearchEvents", raw);
        data.put("dbWriteRowsAfterBatching", writes);
        data.put("batchFlushes", batchFlushes.sum());
        data.put("writeReduction", raw == 0 ? 0 : round(1.0 - ((double) writes / raw)));
        data.put("p95SuggestionLatencyMs", percentile(0.95));
        data.put("p50SuggestionLatencyMs", percentile(0.50));
        return data;
    }

    private long percentile(double p) {
        Long[] values = suggestionLatenciesMs.toArray(Long[]::new);
        if (values.length == 0) {
            return 0;
        }
        java.util.Arrays.sort(values);
        int index = Math.min(values.length - 1, (int) Math.ceil(values.length * p) - 1);
        return values[index];
    }

    private double round(double value) {
        return Math.round(value * 10_000.0) / 10_000.0;
    }
}