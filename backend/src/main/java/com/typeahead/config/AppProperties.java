package com.typeahead.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public class AppProperties {
    private String databasePath = "data/typeahead.db";
    private String datasetPath = "data/query_counts.tsv";
    private Cache cache = new Cache();
    private Batch batch = new Batch();
    private Trending trending = new Trending();
    private Cors cors = new Cors();

    public String getDatabasePath() { return databasePath; }
    public void setDatabasePath(String databasePath) { this.databasePath = databasePath; }
    public String getDatasetPath() { return datasetPath; }
    public void setDatasetPath(String datasetPath) { this.datasetPath = datasetPath; }
    public Cache getCache() { return cache; }
    public void setCache(Cache cache) { this.cache = cache; }
    public Batch getBatch() { return batch; }
    public void setBatch(Batch batch) { this.batch = batch; }
    public Trending getTrending() { return trending; }
    public void setTrending(Trending trending) { this.trending = trending; }
    public Cors getCors() { return cors; }
    public void setCors(Cors cors) { this.cors = cors; }

    public static class Cache {
        private List<String> nodeNames = List.of("cache-node-a", "cache-node-b", "cache-node-c");
        private int virtualNodes = 80;
        private long ttlMs = 60_000;
        public List<String> getNodeNames() { return nodeNames; }
        public void setNodeNames(List<String> nodeNames) { this.nodeNames = nodeNames; }
        public int getVirtualNodes() { return virtualNodes; }
        public void setVirtualNodes(int virtualNodes) { this.virtualNodes = virtualNodes; }
        public long getTtlMs() { return ttlMs; }
        public void setTtlMs(long ttlMs) { this.ttlMs = ttlMs; }
    }

    public static class Batch {
        private long flushIntervalMs = 5_000;
        private int maxEvents = 100;
        public long getFlushIntervalMs() { return flushIntervalMs; }
        public void setFlushIntervalMs(long flushIntervalMs) { this.flushIntervalMs = flushIntervalMs; }
        public int getMaxEvents() { return maxEvents; }
        public void setMaxEvents(int maxEvents) { this.maxEvents = maxEvents; }
    }

    public static class Trending {
        private double decayFactor = 0.92;
        public double getDecayFactor() { return decayFactor; }
        public void setDecayFactor(double decayFactor) { this.decayFactor = decayFactor; }
    }

    public static class Cors {
        private List<String> allowedOrigins = List.of("http://localhost:5173", "http://127.0.0.1:5173");
        public List<String> getAllowedOrigins() { return allowedOrigins; }
        public void setAllowedOrigins(List<String> allowedOrigins) { this.allowedOrigins = allowedOrigins; }
    }
}