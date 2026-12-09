# Testing and Acceptance Checklist

## Automated Test Suites
- **Backend (`cd backend; .\mvnw clean test`):**
  - `BlueprintValidatorTest` (10 tests): JSON parsing, 10-page rule, field/record validation.
  - `GeminiProviderTest` (5 tests): API key checks, markdown fence stripping, retries, error mapping.
  - `DoublyLinkedListTest` (5 tests): `addFirst`, `remove`, `moveToFirst`, `removeLast`, `clear`.
  - `LRUCacheTest` (14 tests): hit/miss/recency/eviction, `maxCapacity`, `labelOf` fallback, `invalidate` epoch bumps, `putIfEpoch` acceptance/rejection, random invariants, 8-thread x 5,000-op stress test.
  - `FlywayMigrationTest` (1 test) & `FlywayConstraintsTest` (7 tests): PostgreSQL 16 schema, RLS, `anon`/`authenticated` privilege revocations, case-insensitive app uniqueness, per-app page constraints, deferrable `page_order` swap, `ON DELETE CASCADE`, `updated_at` triggers.
  - `PersistenceRepositoriesIntegrationTest` (7 tests): `@DataJpaTest` with `ddl-auto=validate`, JSONB tree round-trip, `@Version` `1 -> 2`, projections without JSON, cascade delete.
  - `ApplicationControllerWebMvcTest` (10 tests) & `PageSchemaControllerWebMvcTest` (4 tests): HTTP status codes (`200`, `201`, `204`, `400`, `404`, `409`, `422`, `502`), headers, bean validation.
  - `PageSchemaIntegrationTest` (9 tests): `MISS`/`HIT` headers, edit + snapshot + stale `409`, rollback leaving DB/cache unchanged, app delete evicting cached pages, separate cache keys per app, restore + redo + name-collision `409`, `/api/cache/*` resize & eviction.
  - `BlueprintGenerationIntegrationTest` (6 tests): happy path (1 app + 10 pages, no active TX during AI call), 9/11 pages `422`, duplicate page names `422`, Gemini `502`, 7th-page DB failure rollback, duplicate app `409` without calling AI.
  - `BlueprintJsonImporterIntegrationTest` (2 tests): idempotent 1x/2x import + `.bak-*` creation, malformed file rollback.
  - `PageSchemaConcurrencyIntegrationTest` (5 tests): stale-fill race, non-blocking cache hit & 0 active Hikari connections during sleep, 8-thread concurrent misses with no duplicates, in-flight miss during app delete, concurrent restore vs edit race.
- **Frontend (`cd frontend; npm run build` & `npm run test:e2e`):**
  - `theme-toggle.spec.js`: Light/dark mode toggle and `localStorage` persistence.
  - `multi-app-flow.spec.js`: Open imported app, `MISS` then `HIT`, edit, `409` stale-version conflict + reload, shrink capacity to 2 + evictions, edit x2 + version history + Undo + Redo + stale restore conflict.

## Supabase Readiness Checklist
- [x] `V1__init.sql` enables RLS and revokes `anon`/`authenticated` permissions on all three tables.
- [x] `docker-compose.yml` binds PostgreSQL to `127.0.0.1:5432:5432`.
- [x] `backend/.env.example` documents environment variable loading and session-mode pooler placeholders.
- [x] Secrets scan across tracked files and `main..HEAD` diff shows zero real passwords, JWTs, API keys, or Supabase project refs.
