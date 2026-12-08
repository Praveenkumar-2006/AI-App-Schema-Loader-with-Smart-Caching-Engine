# REST API Documentation

Base URL: `http://localhost:8080`

## Endpoints

### 1. `POST /api/blueprints/generate`
Generates a 10-page blueprint via Gemini, validates it in Java, clears stale cache entries, and saves `backend/data/blueprint.json`.
- **Request:** `{"prompt": "string"}`
- **Response (`200 OK`):** Full `Blueprint` JSON (`appName`, `description`, `pages[10]`).
- **Errors:** `400` (validation failure), `502`/`503` (Gemini failure or missing key).

### 2. `GET /api/blueprints`
Returns the saved `Blueprint` JSON (`404` if none generated yet).

### 3. `GET /api/pages`
Returns `[{"pageId": "...", "pageName": "..."}]` for the 10 pages (`404` if no blueprint exists).

### 4. `GET /api/pages/{id}`
Returns the full `Page` object. Checks the LRU cache first (instant hit); on miss, waits `1,000 ms`, reads storage, caches, and returns (`404` if unknown, never cached).

### 5. `PUT /api/pages/{id}`
Updates `pageName`, `fields`, and optional `records`. Validates, persists to `blueprint.json` first, and invalidates the cache entry only after successful persistence (does not increment `evictions`).
- **Request:** `{"pageName": "string", "fields": [...], "records": [...]}`
- **Response (`200 OK`):** Updated `Page`.

### 6. `GET /api/cache/stats`
Returns:
```json
{
  "capacity": 4,
  "currentSize": 2,
  "hits": 1,
  "misses": 5,
  "totalRequests": 6,
  "hitRatio": 16.67,
  "evictions": 3,
  "lastEvictedPage": "Billing"
}
```

### 7. `GET /api/cache/pages`
Returns cached pages in MRU → LRU order:
```json
{
  "pages": [
    { "pageId": "departments", "pageName": "Departments", "position": "MRU" },
    { "pageId": "patients", "pageName": "Patients", "position": "LRU" }
  ]
}
```
Middle entries have `"position": "MID"`.

### 8. `PUT /api/cache/capacity`
Resizes cache capacity (`1..100`), evicting LRU entries if shrinking.
- **Request:** `{"capacity": 2}`
- **Response (`200 OK`):** Updated `CacheStatsResponse`.

## Error Shape (`ApiErrorResponse`)
```json
{
  "timestamp": "2026-12-03T11:01:57.751877100Z",
  "status": 404,
  "error": "Not Found",
  "message": "Page not found: unknown-id",
  "path": "/api/pages/unknown-id"
}
```
