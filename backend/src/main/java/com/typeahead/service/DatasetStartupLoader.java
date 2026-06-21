package com.typeahead.service;

import com.typeahead.config.AppProperties;
import com.typeahead.model.QueryCandidate;
import com.typeahead.repository.QueryRepository;
import com.typeahead.util.QueryNormalizer;
import java.io.BufferedReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

@Component
public class DatasetStartupLoader implements CommandLineRunner {
    private static final Logger log = LoggerFactory.getLogger(DatasetStartupLoader.class);
    private final QueryRepository repository;
    private final AppProperties properties;

    public DatasetStartupLoader(QueryRepository repository, AppProperties properties) {
        this.repository = repository;
        this.properties = properties;
    }

    @Override
    public void run(String... args) throws Exception {
        if (repository.countQueries() > 0) {
            log.info("Dataset already loaded: {} queries", repository.countQueries());
            return;
        }
        Path dataset = Path.of(properties.getDatasetPath());
        if (!Files.exists(dataset)) {
            log.warn("Dataset file {} not found. Run scripts/download-wikimedia-pageviews.js before starting for the full 100k+ dataset.", dataset.toAbsolutePath());
            return;
        }
        log.info("Loading dataset from {}", dataset.toAbsolutePath());
        int inserted = 0;
        List<QueryCandidate> batch = new ArrayList<>(1_000);
        try (BufferedReader reader = Files.newBufferedReader(dataset, StandardCharsets.UTF_8)) {
            String line;
            boolean first = true;
            while ((line = reader.readLine()) != null) {
                if (first) {
                    first = false;
                    if (line.toLowerCase().startsWith("query\t")) {
                        continue;
                    }
                }
                String[] parts = line.split("\t");
                if (parts.length < 2) {
                    continue;
                }
                String display = QueryNormalizer.display(parts[0]);
                String normalized = QueryNormalizer.normalize(display);
                if (normalized.length() < 2 || normalized.length() > 100) {
                    continue;
                }
                long count;
                try {
                    count = Long.parseLong(parts[1].trim());
                } catch (NumberFormatException ignored) {
                    continue;
                }
                batch.add(new QueryCandidate(normalized, display, count, 0, null));
                if (batch.size() >= 1_000) {
                    inserted += repository.insertInitialRows(batch);
                    batch.clear();
                }
            }
        }
        if (!batch.isEmpty()) {
            inserted += repository.insertInitialRows(batch);
        }
        log.info("Dataset load complete. Insert/update rows attempted: {}. Total rows: {}", inserted, repository.countQueries());
    }
}