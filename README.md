# Search Typeahead System

A local search typeahead system built with Java 21, Spring Boot, React, and SQLite. It serves prefix suggestions, records submitted searches through a batch writer, distributes cached suggestion results across logical cache nodes using consistent hashing, and supports recency-aware trending searches.

## Features

- Up to 10 suggestions for a typed prefix
- Case-insensitive prefix matching
- Suggestions sorted by `log(total_count + 1) + decayed_recent_score`
- React UI with debounced typeahead, keyboard navigation, loading/error states, search submit, cache debug, metrics, and trending searches
- Dummy search API returning `{ "message": "Searched" }`
- SQLite-backed query-count storage
- Distributed in-process cache using consistent hashing over logical cache nodes
- Cache TTL and prefix invalidation after batch flushes
- Batch write buffer that aggregates repeated searches before writing to SQLite
- Metrics for latency, cache hit rate, DB reads, DB writes, and write reduction

## Tech Stack

- Backend: Java 21, Spring Boot 3.5, Maven wrapper
- Frontend: React, Vite
- Database: SQLite
- Dataset: Wikimedia Pageviews dump converted to `query\tcount` TSV

## Architecture

```mermaid
flowchart TD
    UI[React UI] -->|GET /suggest?q=prefix| API[Spring Boot API]
    UI -->|POST /search| SearchAPI[Search API]
    UI -->|GET /trending| TrendingAPI[Trending API]
    UI -->|GET /cache/debug| DebugAPI[Cache Debug API]
    API --> Ring[Consistent Hash Ring]
    Ring --> NodeA[cache-node-a]
    Ring --> NodeB[cache-node-b]
    Ring --> NodeC[cache-node-c]
    NodeA -->|miss| SuggestionService[Suggestion Service]
    NodeB -->|miss| SuggestionService
    NodeC -->|miss| SuggestionService
    SuggestionService --> SQLite[(SQLite query_counts)]
    SearchAPI --> Buffer[Batch Write Buffer]
    Buffer -->|flush by size/time| SQLite
    Buffer --> CacheInvalidation[Prefix Cache Invalidation]
    CacheInvalidation --> Ring
    TrendingAPI --> SQLite
```

## Data Model

```sql
query_counts (
  query_norm TEXT PRIMARY KEY,
  display_query TEXT NOT NULL,
  total_count INTEGER NOT NULL,
  recent_score REAL NOT NULL DEFAULT 0,
  last_searched_at TIMESTAMP,
  updated_at TIMESTAMP NOT NULL
);

recent_buckets (
  query_norm TEXT NOT NULL,
  bucket_start TEXT NOT NULL,
  count INTEGER NOT NULL,
  PRIMARY KEY(query_norm, bucket_start)
);

batch_flush_stats (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  raw_events INTEGER NOT NULL,
  unique_queries INTEGER NOT NULL,
  flushed_at TIMESTAMP NOT NULL
);
```

## Dataset

The project uses Wikimedia Pageviews because the assignment allows page titles or similar text entries, and the pageview dump already contains page title plus frequency count.

Source used by the loader script:

```text
https://dumps.wikimedia.org/other/pageviews/2024/2024-01/pageviews-20240101-000000.gz
```

The downloader parses rows shaped like:

```text
project page_title requests bytes
```

It keeps English Wikipedia page titles, cleans underscores/encoded text, filters special namespace titles, and writes:

```text
query	count
Auld lang syne	1549
Anyone but You	833
```

The generated local dataset currently contains 150,000 TSV rows; after normalization/deduplication the backend loaded 148,636 queries.

## Setup

### 1. Generate dataset

From the repository root:

```powershell
node scripts\download-wikimedia-pageviews.js
```

Optional environment variables:

```powershell
$env:PAGEVIEWS_URL="https://dumps.wikimedia.org/other/pageviews/2024/2024-01/pageviews-20240101-010000.gz"
$env:MAX_ROWS="200000"
node scripts\download-wikimedia-pageviews.js
```

### 2. Run backend

```powershell
cd backend
$env:MAVEN_USER_HOME=(Resolve-Path .).Path + '\.m2'
.\mvnw.cmd "-Dmaven.repo.local=.m2/repository" spring-boot:run
```

Backend URL:

```text
http://localhost:8080
```

SQLite file:

```text
backend/runtime/typeahead-off.db
```

Note: this local demo uses `PRAGMA journal_mode=OFF` because the OneDrive-backed Windows workspace blocked SQLite journal deletion. This improves local demo compatibility but reduces crash durability. For production, use normal SQLite journaling, WAL, PostgreSQL, or MySQL.

### 3. Run frontend

```powershell
cd frontend
npm install
npm run dev -- --host 127.0.0.1
```

Frontend URL:

```text
http://127.0.0.1:5173
```

## API Documentation

### GET `/suggest?q=<prefix>`

Returns up to 10 prefix-matching suggestions.

Example:

```http
GET /suggest?q=bar
```

Response:

```json
[
  { "query": "Barack obama", "count": 597, "score": 6.394 },
  { "query": "Barry Keoghan", "count": 421, "score": 6.045 }
]
```

Behavior:

- Empty prefix returns `[]`
- Missing prefix returns `[]`
- Mixed case is normalized
- No-match prefix returns `[]`
- Results are cached by prefix

### POST `/search`

Records a submitted search and returns a dummy response.

```http
POST /search
Content-Type: application/json

{ "query": "barbie" }
```

Response:

```json
{ "message": "Searched" }
```

The query is added to the batch buffer, not synchronously written to SQLite on every request.

### GET `/trending`

Returns top recency-aware trending searches.

```http
GET /trending
```

### GET `/cache/debug?prefix=<prefix>`

Shows consistent-hashing cache routing.

```json
{
  "prefix": "a",
  "cacheKey": "suggest:a",
  "responsibleNode": "cache-node-b",
  "hit": true,
  "ttlRemainingMs": 55894
}
```

### GET `/metrics`

Returns demo metrics.

```json
{
  "suggestRequests": 46,
  "cacheHits": 17,
  "cacheMisses": 29,
  "cacheHitRate": 0.3696,
  "dbReads": 30,
  "rawSearchEvents": 312,
  "dbWriteRowsAfterBatching": 28,
  "batchFlushes": 5,
  "writeReduction": 0.9103,
  "p95SuggestionLatencyMs": 75,
  "p50SuggestionLatencyMs": 4
}
```

## Ranking and Trending

Basic ranking is by historical count. The enhanced ranking is:

```text
score = log(total_count + 1) + effective_recent_score
```

`recent_score` increases when a query is searched. At read time, recent score decays by age:

```text
effective_recent_score = recent_score * 0.5 ^ (age_minutes / 60)
```

This means a recently searched query can temporarily outrank a historically popular query, but the boost fades over time. This avoids permanently over-ranking a query that was popular only briefly.

## Batch Writes

Search submissions are aggregated in memory:

```text
barbie -> +6
java tutorial -> +3
search systems -> +2
barack obama -> +1
```

Flush happens when either condition is met:

- buffered events reach `app.batch.max-events`, default `100`
- scheduled flush interval passes, default `5000 ms`

On flush, repeated queries are combined into one SQLite UPSERT per unique query. Prefix cache keys for changed queries are invalidated.

Failure trade-off: if the app crashes before a flush, in-memory events can be lost. A stronger production design would write search events to Kafka, Redis Streams, or a local append-only log before acknowledging the request.

## Cache Design

The cache is split into logical nodes:

```text
cache-node-a
cache-node-b
cache-node-c
```

A consistent hash ring with virtual nodes maps each prefix key to one node:

```text
suggest:bar -> cache-node-c
suggest:a   -> cache-node-b
```

Benefits:

- Low-latency reads for repeated prefixes
- Predictable cache ownership
- Easy demonstration of distributed cache routing
- Adding/removing nodes remaps only part of the keyspace

## Performance Report

Measured locally after loading 148,636 queries.

Benchmark command:

```powershell
node scripts\benchmark.js
```

Observed benchmark output:

```json
{
  "suggestRequests": 40,
  "p50Ms": 12,
  "p95Ms": 101,
  "backendMetrics": {
    "suggestRequests": 46,
    "cacheHits": 17,
    "cacheMisses": 29,
    "cacheHitRate": 0.3696,
    "dbReads": 30,
    "rawSearchEvents": 312,
    "dbWriteRowsAfterBatching": 28,
    "batchFlushes": 5,
    "writeReduction": 0.9103,
    "p95SuggestionLatencyMs": 75,
    "p50SuggestionLatencyMs": 4
  }
}
```

Interpretation:

- Backend p50 suggestion latency was 4 ms after warmup.
- Backend p95 suggestion latency was 75 ms.
- Client-observed p95 was 101 ms including HTTP/fetch overhead.
- 312 raw search events were reduced to 28 actual DB write rows, a 91.03% write reduction.
- Cache hit rate depends on repeated prefixes; it increases as users type common prefixes repeatedly.

## Important Trade-offs

- SQLite is enough for local demo reliability, but a production system should use a managed database.
- In-process cache is easy to demo, but real distributed deployment would use Redis/Memcached clusters.
- Batch writes reduce write pressure but introduce eventual consistency.
- In-memory batching can lose unflushed searches on crash.
- Cache TTL and prefix invalidation balance freshness against low latency.
- Recency-aware ranking improves trend responsiveness but needs decay to prevent stale trends.

