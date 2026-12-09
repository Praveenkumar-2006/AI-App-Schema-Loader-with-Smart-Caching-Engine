# Architecture Overview

## Components
1. **Database & Migrations (`backend/src/main/resources/db/migration/V1__init.sql`):**
   - Flyway owns the schema; Hibernate runs with `ddl-auto=validate`.
   - Tables: `applications` (case-insensitive unique `name`), `schemas` (`JSONB` `schema_json`, optimistic-lock `version >= 1`, unique `(application_id, page_name)`, deferrable `(application_id, page_order)`), and `schema_versions` (append-only snapshots).
   - RLS is enabled on all three tables with `anon` and `authenticated` privileges revoked.
2. **Persistence Layer (`com.schema.loader.persistence`):**
   - `ApplicationEntity`, `PageSchemaEntity`, `PageSchemaVersionEntity` (no `@OneToMany` collections; `ON DELETE CASCADE` in PostgreSQL).
   - `ApplicationRepository` (single-query `LEFT JOIN + GROUP BY` summaries, `existsByNameIgnoreCase`, `touchUpdatedAt`), `PageSchemaRepository` (non-JSON summaries, IDs, counts), `PageSchemaVersionRepository`.
3. **Custom Global LRU Cache (`com.schema.loader.cache`):**
   - `LRUCache<UUID, CachedPage>` (`pageSchemaCache` bean) backed by `HashMap` + sentinel `DoublyLinkedList`, guarded by `ReentrantLock`, default capacity `4`, max `100`.
   - `invalidationEpoch` increments on `invalidate`, `invalidateAll`, and `clear` (never on eviction or `resize`). `putIfEpoch` rejects stale fills from in-flight misses if an invalidation occurred after the read started.
   - `CacheInvalidationListener` listens to `PagesChangedEvent` at `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` so rollbacks never evict the cache.
4. **AI & Validation Layer (`com.schema.loader.ai`, `com.schema.loader.validation`, `com.schema.loader.service.BlueprintMapper`):**
   - `GeminiProvider` + `BlueprintValidator` + `PageValidator` + `BlueprintMapper` enforce 10 distinct pages with ordered `fields` and `records` arrays and legacy `pageKey` strings.
   - `BlueprintGenerationService` calls Gemini **outside** any DB transaction, then delegates to `BlueprintPersistenceService` (`@Transactional`) to insert the application and all 10 pages atomically.
5. **Reader / Writer / Delay Discipline (`PageSchemaReader`, `PageSchemaWriter`, `PageSchemaService`):**
   - `PageSchemaReader.loadPage(UUID)` is a separate `@Transactional(readOnly = true)` bean so the JDBC connection is released before `PageSchemaService.getPage(UUID)` sleeps `app.storage.delay-ms` (`1,000 ms`) on a cache miss.
   - `GET /api/schemas/{id}` returns `X-Cache` (`HIT`/`MISS`), `X-DB-Millis`, and `X-Simulated-Delay-Millis`.
   - `PageSchemaWriter` handles both `PUT /api/schemas/{id}` and `POST /api/schemas/{id}/versions/{n}/restore` in one transaction using a shared `applyUpdate` helper (optimistic lock -> snapshot previous state -> update live row -> touch parent app -> publish `PagesChangedEvent`).
6. **Importer (`BlueprintJsonImporter`):**
   - Active only under Spring profile `migrate-json`; backs up `blueprint.json`, imports idempotently in one transaction, verifies JSON trees, and logs the legacy-to-UUID mapping table.
7. **React + Vite Frontend (`frontend/`):**
   - Hash-based routing (`#/` and `#/apps/<id>`), `ApplicationsPage`, `CreateApplicationModal`, `ApplicationViewerPage` (`PageSidebar`, `PageViewer`, `PageEditor`, `VersionHistoryPanel` with snapshot diff and Undo/Redo), and global `CacheInspector`.
