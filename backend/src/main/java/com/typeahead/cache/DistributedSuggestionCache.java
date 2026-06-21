package com.typeahead.cache;

import com.typeahead.config.AppProperties;
import com.typeahead.model.CacheLookup;
import com.typeahead.model.SuggestionResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class DistributedSuggestionCache {
    private final ConsistentHashRing ring;
    private final Map<String, CacheNode<List<SuggestionResponse>>> nodes = new HashMap<>();
    private final long ttlMs;

    public DistributedSuggestionCache(AppProperties properties) {
        this.ring = new ConsistentHashRing(properties.getCache().getNodeNames(), properties.getCache().getVirtualNodes());
        for (String nodeName : properties.getCache().getNodeNames()) {
            nodes.put(nodeName, new CacheNode<>(nodeName));
        }
        this.ttlMs = properties.getCache().getTtlMs();
    }

    public CacheLookup<List<SuggestionResponse>> get(String key) {
        CacheNode<List<SuggestionResponse>> node = nodeFor(key);
        CacheEntry<List<SuggestionResponse>> entry = node.get(key);
        if (entry == null) {
            return new CacheLookup<>(node.name(), false, 0, null);
        }
        return new CacheLookup<>(node.name(), true, entry.ttlRemainingMs(), entry.value());
    }

    public void put(String key, List<SuggestionResponse> value) {
        nodeFor(key).put(key, value, ttlMs);
    }

    public CacheLookup<List<SuggestionResponse>> debug(String key) {
        return get(key);
    }

    public void invalidatePrefixes(String queryNorm) {
        int maxPrefixLength = Math.min(queryNorm.length(), 64);
        for (int i = 1; i <= maxPrefixLength; i++) {
            String key = "suggest:" + queryNorm.substring(0, i);
            nodeFor(key).remove(key);
        }
    }

    private CacheNode<List<SuggestionResponse>> nodeFor(String key) {
        String nodeName = ring.nodeFor(key);
        return nodes.get(nodeName);
    }
}