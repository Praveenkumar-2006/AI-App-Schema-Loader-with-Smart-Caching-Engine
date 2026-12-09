# Pull Request Draft — Multi-Application PostgreSQL & Smart Caching Engine

## Summary
- Migrated schema storage from single-file `backend/data/blueprint.json` to PostgreSQL 16 (Flyway `V1__init.sql` + Spring Data JPA with `ddl-auto=validate`), supporting multiple applications, 10-page blueprints, and append-only version history (`schema_versions`).
- Refactored the custom `LRUCache` (`HashMap` + `DoublyLinkedList` + `ReentrantLock`) to generic `LRUCache<UUID, CachedPage>` with invalidation-epoch stale-fill protection (`putIfEpoch`), `AFTER_COMMIT` invalidation (`CacheInvalidationListener`), and `maxCapacity` in `/api/cache/stats`.
- Enforced transaction/delay boundaries: Gemini calls and `1,000 ms` simulated miss delays execute outside any database transaction, JDBC connection, or cache lock.
- Added `/api/applications/*`, `/api/applications/generate`, `/api/schemas/*`, `/api/schemas/{id}/versions/*/restore`, and an idempotent `migrate-json` importer (`BlueprintJsonImporter`).
- Rebuilt the React 19 + Vite + Tailwind 4 frontend with "My Applications", Gemini generation modal, page viewer (`X-Cache` + timing headers), optimistic-lock editor (`409` reload), version history with field diffs and server-side Undo/Redo, and the global Cache Inspector.

## Migration Notes
1. Start local PostgreSQL: `docker compose up -d --wait postgres`.
2. Run the one-time importer if migrating an existing `backend/data/blueprint.json`:
   `cd backend; .\mvnw spring-boot:run "-Dspring-boot.run.profiles=migrate-json"`
   (Creates a `.bak-*` backup and skips idempotently if the application already exists.)
3. For Supabase: use the **session-mode pooler** (`sslmode=require`) for the app, a **direct or session** connection for Flyway (`MIGRATION_DB_*`), remove `public` from Data API exposed schemas, and connect as the table owner.

## How to Test (Verified Results)
- **Backend (`cd backend; .\mvnw clean test`):** `87` tests run, `0` failures, `0` errors, `0` skipped (unit, `@WebMvcTest`, Flyway/Testcontainers, concurrency, generation, and importer suites).
- **Frontend (`cd frontend; npm run build` & `npm run test:e2e`):** `vite build` succeeded (`267 ms`), Playwright E2E `3 passed (22.9s)` (`theme-toggle.spec.js` + `multi-app-flow.spec.js`).
- **Security & Quality Gates:** `npm audit` reported `0` vulnerabilities (`123` packages); secrets scan across tracked files and `main..HEAD` diff found zero real passwords, JWTs, API keys, or Supabase project refs; `pom.xml` and `src/main/java` contain zero caching libraries or `LinkedHashMap`.

## Known Limitations
- Simulated `1,000 ms` read delay (`app.storage.delay-ms`) uses `Thread.sleep` on the request thread during cache misses.
- No authentication/authorization layer yet (intended for local/single-tenant or behind an authenticated gateway).
- `CacheInvalidationListener` and `pageSchemaCache` are single-node in-memory; multi-instance deployments would share DB state without cross-node cache invalidation.

## Open Decisions
1. **Manual page add/remove vs. the 10-page rule:** Currently `POST`/`DELETE` for individual pages are omitted to preserve the 10-page invariant per application.
2. **Authentication and ownership:** Whether to add user accounts/JWTs and per-user `applications` ownership before exposing publicly.
3. **Cache TTL:** Whether to add an optional TTL alongside LRU eviction.
4. **Case sensitivity of `page_name`:** `applications.name` is unique case-insensitively (`lower(name)`), while `schemas (application_id, page_name)` is currently case-sensitive in PostgreSQL (`uq_schemas_app_name`), though `BlueprintMapper` checks generated page names case-insensitively.
