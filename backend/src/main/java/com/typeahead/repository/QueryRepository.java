package com.typeahead.repository;

import com.typeahead.model.PendingBatchItem;
import com.typeahead.model.QueryCandidate;
import jakarta.annotation.PostConstruct;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class QueryRepository {
    private final JdbcTemplate jdbc;

    private final RowMapper<QueryCandidate> candidateMapper = (rs, rowNum) -> {
        Timestamp ts = rs.getTimestamp("last_searched_at");
        return new QueryCandidate(
                rs.getString("query_norm"),
                rs.getString("display_query"),
                rs.getLong("total_count"),
                rs.getDouble("recent_score"),
                ts == null ? null : ts.toInstant()
        );
    };

    public QueryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @PostConstruct
    public void init() {
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS query_counts (
                    query_norm TEXT PRIMARY KEY,
                    display_query TEXT NOT NULL,
                    total_count INTEGER NOT NULL,
                    recent_score REAL NOT NULL DEFAULT 0,
                    last_searched_at TIMESTAMP,
                    updated_at TIMESTAMP NOT NULL
                )
                """);
        jdbc.execute("CREATE INDEX IF NOT EXISTS idx_query_counts_prefix ON query_counts(query_norm)");
        jdbc.execute("CREATE INDEX IF NOT EXISTS idx_query_counts_total ON query_counts(total_count DESC)");
        jdbc.execute("CREATE INDEX IF NOT EXISTS idx_query_counts_recent ON query_counts(recent_score DESC)");
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS recent_buckets (
                    query_norm TEXT NOT NULL,
                    bucket_start TEXT NOT NULL,
                    count INTEGER NOT NULL,
                    PRIMARY KEY(query_norm, bucket_start)
                )
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS batch_flush_stats (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    raw_events INTEGER NOT NULL,
                    unique_queries INTEGER NOT NULL,
                    flushed_at TIMESTAMP NOT NULL
                )
                """);
    }

    public long countQueries() {
        Long value = jdbc.queryForObject("SELECT COUNT(*) FROM query_counts", Long.class);
        return value == null ? 0 : value;
    }

    public List<QueryCandidate> findSuggestionCandidates(String prefix, int perStrategyLimit) {
        String upper = prefix + "\uffff";
        Map<String, QueryCandidate> merged = new LinkedHashMap<>();
        String base = """
                SELECT query_norm, display_query, total_count, recent_score, last_searched_at
                FROM query_counts
                WHERE query_norm >= ? AND query_norm < ?
                """;
        jdbc.query(base + " ORDER BY total_count DESC LIMIT ?", candidateMapper, prefix, upper, perStrategyLimit)
                .forEach(candidate -> merged.put(candidate.queryNorm(), candidate));
        jdbc.query(base + " ORDER BY recent_score DESC, total_count DESC LIMIT ?", candidateMapper, prefix, upper, perStrategyLimit)
                .forEach(candidate -> merged.put(candidate.queryNorm(), candidate));
        return new ArrayList<>(merged.values());
    }

    public List<QueryCandidate> findTrendingCandidates(int limit) {
        return jdbc.query("""
                SELECT query_norm, display_query, total_count, recent_score, last_searched_at
                FROM query_counts
                WHERE recent_score > 0
                ORDER BY recent_score DESC, total_count DESC
                LIMIT ?
                """, candidateMapper, limit);
    }

    @Transactional
    public int upsertBatch(List<PendingBatchItem> items, double decayFactor) {
        if (items.isEmpty()) {
            return 0;
        }
        Instant now = Instant.now();
        jdbc.batchUpdate("""
                INSERT INTO query_counts(query_norm, display_query, total_count, recent_score, last_searched_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT(query_norm) DO UPDATE SET
                    display_query = excluded.display_query,
                    total_count = query_counts.total_count + excluded.total_count,
                    recent_score = (query_counts.recent_score * ?) + excluded.recent_score,
                    last_searched_at = excluded.last_searched_at,
                    updated_at = excluded.updated_at
                """, items, items.size(), (PreparedStatement ps, PendingBatchItem item) -> {
            ps.setString(1, item.queryNorm());
            ps.setString(2, item.displayQuery());
            ps.setLong(3, item.count());
            ps.setDouble(4, item.count());
            ps.setTimestamp(5, Timestamp.from(now));
            ps.setTimestamp(6, Timestamp.from(now));
            ps.setDouble(7, decayFactor);
        });

        String bucket = now.toString().substring(0, 13) + ":00:00Z";
        jdbc.batchUpdate("""
                INSERT INTO recent_buckets(query_norm, bucket_start, count)
                VALUES (?, ?, ?)
                ON CONFLICT(query_norm, bucket_start) DO UPDATE SET
                    count = recent_buckets.count + excluded.count
                """, items, items.size(), (PreparedStatement ps, PendingBatchItem item) -> {
            ps.setString(1, item.queryNorm());
            ps.setString(2, bucket);
            ps.setLong(3, item.count());
        });

        jdbc.update("INSERT INTO batch_flush_stats(raw_events, unique_queries, flushed_at) VALUES (?, ?, ?)",
                items.stream().mapToLong(PendingBatchItem::count).sum(), items.size(), Timestamp.from(now));
        return items.size();
    }

    @Transactional
    public int insertInitialRows(List<QueryCandidate> items) {
        if (items.isEmpty()) {
            return 0;
        }
        Instant now = Instant.now();
        int[][] counts = jdbc.batchUpdate("""
                INSERT INTO query_counts(query_norm, display_query, total_count, recent_score, updated_at)
                VALUES (?, ?, ?, 0, ?)
                ON CONFLICT(query_norm) DO UPDATE SET
                    total_count = max(query_counts.total_count, excluded.total_count),
                    display_query = excluded.display_query,
                    updated_at = excluded.updated_at
                """, items, items.size(), (PreparedStatement ps, QueryCandidate item) -> {
            ps.setString(1, item.queryNorm());
            ps.setString(2, item.displayQuery());
            ps.setLong(3, item.totalCount());
            ps.setTimestamp(4, Timestamp.from(now));
        });
        int total = 0;
        for (int[] batchCounts : counts) {
            for (int count : batchCounts) {
                total += count;
            }
        }
        return total;
    }
}