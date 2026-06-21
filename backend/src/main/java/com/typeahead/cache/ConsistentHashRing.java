package com.typeahead.cache;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;

public class ConsistentHashRing {
    private final NavigableMap<Long, String> ring = new TreeMap<>();

    public ConsistentHashRing(List<String> nodeNames, int virtualNodes) {
        for (String nodeName : nodeNames) {
            for (int i = 0; i < virtualNodes; i++) {
                ring.put(hash(nodeName + "#" + i), nodeName);
            }
        }
    }

    public String nodeFor(String key) {
        if (ring.isEmpty()) {
            throw new IllegalStateException("No cache nodes configured");
        }
        long hash = hash(key);
        Long selected = ring.ceilingKey(hash);
        if (selected == null) {
            selected = ring.firstKey();
        }
        return ring.get(selected);
    }

    public List<String> nodes() {
        return new ArrayList<>(ring.values().stream().distinct().toList());
    }

    private long hash(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return ByteBuffer.wrap(bytes).getLong() & Long.MAX_VALUE;
        } catch (Exception e) {
            throw new IllegalStateException("Unable to hash cache key", e);
        }
    }
}