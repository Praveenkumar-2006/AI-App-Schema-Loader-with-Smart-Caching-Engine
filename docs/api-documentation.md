# REST API Documentation

Base URL: `http://localhost:8080`

## Applications

### 1. `POST /api/applications/generate`
Generates a 10-page blueprint via Gemini (outside any DB transaction), validates it in Java, and persists the application and all 10 pages in a single PostgreSQL transaction.
- **Request:** `{"name": "string", "description": "string", "category": "string (optional)"}`
- **Response (`201 Created`):** `{"application": ApplicationSummaryResponse, "pages": PageSchemaSummaryResponse[10]}` (no JSON payloads).
- **Errors:** `400` (blank name/description), `409` (duplicate name ignoring case), `422` (invalid 10-page structure), `502`/`504` (Gemini failure/timeout).

### 2. `POST /api/applications`
Creates application metadata without pages.
- **Request:** `{"name": "string", "description": "string", "category": "string"}`
- **Response (`201 Created`):** `ApplicationResponse`.
- **Errors:** `400` (validation), `409` (duplicate name ignoring case).

### 3. `GET /api/applications`
Returns `ApplicationSummaryResponse[]` ordered by `lastUpdated` descending (`id`, `name`, `description`, `category`, `pageCount`, `lastUpdated`).

### 4. `GET /api/applications/{id}`
Returns `ApplicationResponse` (`404` if unknown, `400` if malformed UUID).

### 5. `PUT /api/applications/{id}`
Updates application metadata (`name`, `description`, `category`).
- **Response (`200 OK`):** Updated `ApplicationResponse` (`404` if unknown, `409` if name conflicts).

### 6. `DELETE /api/applications/{id}`
Deletes the application (cascading to `schemas` and `schema_versions` in PostgreSQL) and evicts all of its cached pages after commit.
- **Response (`204 No Content`):** Empty body (`404` if unknown).

### 7. `GET /api/applications/{id}/schemas`
Returns ordered `PageSchemaSummaryResponse[]` (`id`, `pageName`, `pageOrder`, `version`, `updatedAt`). Never includes `schemaJson`, never applies the simulated delay, and never caches.

## Page Schemas & Version History

### 8. `GET /api/schemas/{id}`
Returns `PageSchemaResponse` (`id`, `applicationId`, `applicationName`, `pageName`, `pageOrder`, `version`, `schemaJson`).
- Checks the global `pageSchemaCache` (`LRUCache<UUID, CachedPage>`) first.
- On **HIT**: returns immediately (`X-Cache: HIT`, `X-DB-Millis: 0`, `X-Simulated-Delay-Millis: 0`).
- On **MISS**: loads from PostgreSQL, sleeps `app.storage.delay-ms` (default `1000 ms`) outside any DB transaction or cache lock, inserts into cache via `putIfEpoch`, and sets `X-Cache: MISS`, `X-DB-Millis`, `X-Simulated-Delay-Millis`.

### 9. `PUT /api/schemas/{id}`
Optimistically locked update (`version` must match current DB version). Inserts an append-only `schema_versions` snapshot of the previous state, increments `version`, touches parent `applications.updated_at`, and invalidates the cache entry `AFTER_COMMIT`.
- **Request:** `{"pageName": "string", "schemaJson": { ... }, "version": 1, "changeSummary": "string (optional)"}`
- **Response (`200 OK`):** Updated `PageSchemaResponse`.
- **Errors:** `400` (malformed payload/UUID), `404` (unknown id), `409` (stale `version` or duplicate `pageName` in app), `422` (blank `pageName` or non-object `schemaJson`).

### 10. `GET /api/schemas/{id}/versions`
Returns `PageSchemaVersionSummaryResponse[]` ordered by `versionNumber` descending (`id`, `versionNumber`, `pageName`, `changeSummary`, `createdAt`). Does not include `schemaSnapshot`.

### 11. `GET /api/schemas/{id}/versions/{n}`
Returns `PageSchemaVersionResponse` including `schemaSnapshot` (`404` if unknown).

### 12. `POST /api/schemas/{id}/versions/{n}/restore`
Append-only restore: snapshots the current live state as a new history row, copies `pageName` and `schemaSnapshot` from version `n` onto the live row, increments `version`, and invalidates the cache `AFTER_COMMIT`.
- **Request:** `{"version": 3, "changeSummary": "string (optional, defaults to 'Restored from version n')"}`
- **Response (`200 OK`):** `RestorePageVersionResponse` (`id`, `pageName`, `pageOrder`, `version`, `updatedAt`, `restoredFromVersion`, `previousVersion`).
- **Errors:** `404` (unknown page or version `n`), `409` (stale `version` or restored `pageName` collides with another page in the same application).

## Cache Inspection & Control

### 13. `GET /api/cache/stats`
```json
{
  "capacity": 4,
  "maxCapacity": 100,
  "currentSize": 2,
  "hits": 1,
  "misses": 5,
  "totalRequests": 6,
  "hitRatio": 16.67,
  "evictions": 3,
  "lastEvictedPage": "Hospital Management System / Billing"
}
```

### 14. `GET /api/cache/pages`
Returns cached pages in MRU → LRU order:
```json
{
  "pages": [
    {
      "pageId": "4f0de7c2-4695-49da-ad02-c33dcbc040d2",
      "applicationName": "Hospital Management System",
      "pageName": "Patients",
      "position": "MRU"
    }
  ]
}
```

### 15. `PUT /api/cache/capacity`
Resizes cache capacity (`1..maxCapacity`), evicting LRU entries immediately if shrinking (`400` if out of range).
- **Request:** `{"capacity": 2}`
- **Response (`200 OK`):** Updated `CacheStatsResponse`.

## Error Shape (`ApiErrorResponse`)
```json
{
  "timestamp": "2026-12-09T11:01:57.751877100Z",
  "status": 409,
  "error": "Conflict",
  "message": "Version conflict: expected 2 but got 1",
  "path": "/api/schemas/4f0de7c2-4695-49da-ad02-c33dcbc040d2"
}
```
