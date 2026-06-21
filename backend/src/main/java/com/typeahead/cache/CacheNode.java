package com.typeahead.cache;

import java.util.concurrent.ConcurrentHashMap;

class CacheNode<T> {
    private final String name;
    private final ConcurrentHashMap<String, CacheEntry<T>> entries = new ConcurrentHashMap<>();

    CacheNode(String name) {
        this.name = name;
    }

    String name() {
        return name;
    }

    CacheEntry<T> get(String key) {
        CacheEntry<T> entry = entries.get(key);
        if (entry != null && entry.isExpired()) {
            entries.remove(key);
            return null;
        }
        return entry;
    }

    void put(String key, T value, long ttlMs) {
        entries.put(key, new CacheEntry<>(value, System.currentTimeMillis() + ttlMs));
    }

    void remove(String key) {
        entries.remove(key);
    }
}

record CacheEntry<T>(T value, long expiresAtMs) {
    boolean isExpired() {
        return System.currentTimeMillis() > expiresAtMs;
    }

    long ttlRemainingMs() {
        return Math.max(0, expiresAtMs - System.currentTimeMillis());
    }
}