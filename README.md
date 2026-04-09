# Transportation System — Elasticsearch Optimization

Production-ready Spring Boot system with PostgreSQL as source of truth
and Elasticsearch for sub-100ms LR number search.

---

## Project Structure

```
src/main/java/com/optimization/
├── ElasticsearchOptimizationApplication.java   # @EnableJpaRepositories + @EnableElasticsearchRepositories separated
├── config/
│   ├── AsyncConfig.java                        # Thread pool for ES background indexing
│   └── ElasticsearchConfig.java                # Index creation + mapping validation on startup
├── controller/
│   ├── OrderController.java                    # POST /api/orders, POST /api/orders/sync
│   └── SearchController.java                   # GET /api/search/lr/{lrNumber}
├── dto/
│   ├── CreateOrderRequest.java                 # Validated API input (not raw entity)
│   └── ApiResponse.java                        # Uniform response envelope
├── entity/
│   ├── OrderEntity.java                        # JPA entity → PostgreSQL lr_records table
│   └── LRDocument.java                         # ES document → lr_index (keyword mapping)
├── exception/
│   ├── LRNotFoundException.java                # → HTTP 404
│   ├── DuplicateLRException.java               # → HTTP 409
│   └── GlobalExceptionHandler.java             # Maps exceptions to HTTP responses
├── repository/
│   ├── jpa/OrderRepository.java                # JPA repository (PostgreSQL)
│   └── es/LRRepository.java                    # ES repository
└── service/
    ├── OrderService.java / impl/OrderServiceImpl.java
    ├── SearchService.java / impl/SearchServiceImpl.java
    └── ElasticSyncService.java / impl/ElasticSyncServiceImpl.java
```

---

## Prerequisites

- Java 17+
- PostgreSQL 14+
- Elasticsearch 8.x (security disabled for local dev, or add credentials in application.yaml)

### Option A: Start Elasticsearch with Docker Compose
```bash
docker compose up -d elasticsearch

# Verify
curl http://localhost:9200
```

### Option B: Start Elasticsearch as a standalone container
```bash
# Elasticsearch 8.x with security disabled (local dev)
docker run -d --name elasticsearch \
  -p 9200:9200 \
  -e "discovery.type=single-node" \
  -e "xpack.security.enabled=false" \
  -e "xpack.security.http.ssl.enabled=false" \
  docker.elastic.co/elasticsearch/elasticsearch:8.13.0

# Verify
curl http://localhost:9200
```

### Which one should I use?

- Use `docker-compose.yml` if you want the project to be reproducible and easy to start.
- Use a standalone container if you already manage Elasticsearch separately and just want a quick local instance.
- In both cases, the app can keep using `http://localhost:9200` from `src/main/resources/application.yaml`.

### PostgreSQL setup
```sql
CREATE DATABASE elasticsearch_optimization;
-- Note: original had typo "elsaticsearch_optimization" — fixed in application.yaml
```

---

## Running

```bash
mvn spring-boot:run
```

On startup, `ElasticsearchConfig` will:
1. Check if `lr_index` exists in ES
2. Create it with the correct mapping if not found
3. Log a warning if it already exists (in case you need to re-map)

---

## API Reference

### 1. Create Order
```bash
POST /api/orders
Content-Type: application/json

{
  "lrNumber": 1001234,
  "bookingDate": "2024-06-15",
  "consignorName": "ABC Traders",
  "consigneeName": "XYZ Distributors",
  "origin": "Mumbai",
  "destination": "Pune",
  "vehicleNumber": "MH12AB1234",
  "materialType": "Electronics",
  "weightKg": 500,
  "freightCharge": 12500.00,
  "deliveryStatus": "PENDING"
}
```

Response `201 Created`:
```json
{
  "success": true,
  "data": { "lrNumber": 1001234, "origin": "Mumbai", ... }
}
```

Error `400 Bad Request` (missing lrNumber):
```json
{ "success": false, "message": "Validation failed: lrNumber: lrNumber is required" }
```

Error `409 Conflict` (duplicate lrNumber):
```json
{ "success": false, "message": "LR number already exists: 1001234" }
```

---

### 2. Search by LR Number
```bash
# Preferred: path variable
GET /api/search/lr/1001234

# Backward compatible: query param
GET /api/search/search-by-lr?lrNumber=1001234
```

Response `200 OK` (with search time in ms):
```json
{
  "success": true,
  "data": {
    "id": "1001234",
    "lrNumber": "1001234",
    "bookingDate": "2024-06-15",
    "origin": "Mumbai",
    "destination": "Pune",
    ...
  },
  "searchTimeMs": 4
}
```

Response `404 Not Found`:
```json
{ "success": false, "message": "LR number not found: 9999999" }
```

---

### 3. Bulk Sync (PostgreSQL → Elasticsearch)
```bash
POST /api/orders/sync
```

Response `200 OK`:
```json
{
  "success": true,
  "data": {
    "recordsSynced": 150000,
    "durationMs": 45231
  }
}
```

Use this whenever:
- First deployment (fresh ES index)
- After deleting/recreating the ES index (mapping change)
- After ES downtime (to re-sync missed records)

---

## All Bugs Fixed

### Bug 1 — "Record count does not increase"
**Root cause:** Controller accepted `@RequestBody OrderEntity` directly. If client omits
`lrNumber`, Hibernate receives an entity with `id=null`. Since `lrNumber` is `@Id`
without `@GeneratedValue`, Hibernate throws or silently no-ops.

**Fix:** Introduced `CreateOrderRequest` DTO with `@NotNull @Valid`. Missing `lrNumber`
now returns HTTP 400 before the service layer is ever reached.

---

### Bug 2 — "Older records not searchable"
**Root cause:** Records saved directly to PostgreSQL (before ES was added, or when ES
was down) were never indexed.

**Fix:** `POST /api/orders/sync` bulk-syncs all PostgreSQL records to Elasticsearch using
`_bulk` API (batches of 1000). Run once after deployment or whenever sync gaps occur.

---

### Bug 3 — "LONG vs KEYWORD confusion"
**Root cause:** `lrNumber` was sometimes mapped as `long` in ES, causing mismatches
when queried as a String.

**Fix:** `lrNumber` is always `FieldType.Keyword` (stored as String). ES `term` query on
a keyword field is exact-match by definition. See `LRDocument.java` for the full explanation.

---

### Bug 4 — Deprecated / incorrect ES query API
**Root cause:** Using old `QueryBuilders.termQuery()` (from the deprecated HLRC).

**Fix:** Using `NativeQuery.builder()` with the new ES Java Client lambda DSL
(`q -> q.term(t -> t.field("lrNumber").value(lrNumber))`). This is the correct API
for Spring Data Elasticsearch 5.x + ES 8.x.

---

### Bug 5 — Index mapping mismatch
**Root cause:** ES index created on first run with inferred mapping. After adding
`@Field` annotations in `LRDocument`, the old mapping stays in place (ES doesn't
auto-update). New documents with `LocalDate` bookingDate get rejected if old mapping
stored it as a plain string.

**Fix:** `ElasticsearchConfig` creates the index with explicit mapping on startup if
it doesn't exist. If you change the mapping, delete the index and let it recreate:
```bash
curl -X DELETE http://localhost:9200/lr_index
# Restart app → index recreated with correct mapping
# Then run POST /api/orders/sync to reindex all data
```

---

### Bug 6 — @Async silently failing
**Root cause:** `SimpleAsyncTaskExecutor` (Spring default) creates one thread per task
and has no queue. Under load, async tasks pile up and OOM the JVM. Also, uncaught
exceptions from `@Async void` methods are silently swallowed by default.

**Fix:** `AsyncConfig` configures a proper `ThreadPoolTaskExecutor` (core=5, max=20,
queue=500) with `CallerRunsPolicy` for graceful overload handling. Implements
`AsyncConfigurer.getAsyncUncaughtExceptionHandler()` so all async failures are logged.

---

### Bug 7 — Slow bulk sync using saveAll() loop
**Root cause:** `repository.saveAll(list)` under the hood calls `save()` per document =
one HTTP request per document. For 100,000 records = 100,000 HTTP round trips.

**Fix:** `ElasticSyncServiceImpl.bulkIndex()` uses `elasticsearchOperations.bulkIndex()`
which sends all documents in one `_bulk` API call per batch of 1000.

---

### Bug 8 — Repository scan conflict (JPA vs ES)
**Root cause:** Without `@EnableJpaRepositories` and `@EnableElasticsearchRepositories`
pointing to separate packages, Spring tries to apply both JPA and ES proxies to all
repositories → startup failure.

**Fix:** Main class explicitly scopes each:
```java
@EnableJpaRepositories(basePackages = "com.optimization.repository.jpa")
@EnableElasticsearchRepositories(basePackages = "com.optimization.repository.es")
```

---

### Bug 9 — application.yaml typo
**Root cause:** DB name `elsaticsearch_optimization` (typo) → connection refused.
**Fix:** Corrected to `elasticsearch_optimization`.

---

## Performance

| Operation         | Mechanism              | Expected time |
|-------------------|------------------------|---------------|
| Search by LR      | ES GET-by-_id (O(1))   | < 5ms         |
| Search (fallback) | ES term query (keyword)| < 20ms        |
| Total API time    | Including network/JSON | < 100ms       |
| Create order (DB) | PostgreSQL INSERT      | < 10ms        |
| ES index (async)  | Background thread      | 0ms (client)  |
| Bulk sync 100k    | _bulk API, 1000/batch  | ~30-60 seconds|
| Bulk sync 1M      | _bulk API, 1000/batch  | ~5-10 minutes |

---

## Scalability Notes

- **1M+ records:** The current single-shard setup handles up to ~50GB data comfortably.
  For larger datasets, increase shards to 3-5 at index creation time (cannot change after).
- **High write throughput:** Increase `refreshInterval` to `"30s"` during bulk loads.
  Restore to `"1s"` after. This dramatically speeds up bulk indexing.
- **Mapping changes in production:** Use index aliases + `_reindex` API for zero-downtime
  mapping updates. Never delete a production index directly.
- **ES downtime resilience:** Consider writing failed LR numbers to a retry table in
  PostgreSQL. A scheduled job can re-sync them when ES comes back up.
