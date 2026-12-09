# AI App Schema Loader with Smart Caching Engine

A full-stack Java Spring Boot + React/Vite application that generates validated 10-page application blueprints using Google Gemini, stores multi-application schemas and append-only version history in PostgreSQL, simulates a `1,000 ms` storage read delay on full-page cache misses, and accelerates repeated reads through a custom thread-safe `HashMap` + `DoublyLinkedList` LRU cache.

## Tech Stack
- **Backend:** Java 21, Spring Boot 3.5.16, Spring Data JPA/Hibernate 6 (`ddl-auto=validate`), Flyway, Maven Wrapper, Google Gen AI Java SDK (`2.6.0`)
- **Frontend:** React 19, Vite 8, Tailwind CSS 4 (plain JavaScript, hash routing)
- **Database:** PostgreSQL 16 (local Docker for development, Supabase PostgreSQL for managed deployment)
- **Cache:** Custom global `LRUCache<UUID, CachedPage>` (`HashMap` + sentinel `DoublyLinkedList`, `ReentrantLock`, invalidation-epoch stale-fill protection)

## Database & Caching Model
- **Tables (`V1__init.sql`):**
  - `applications` (case-insensitive unique `name`, `description`, `category`, `created_at`, `updated_at`)
  - `schemas` (10 pages per generated app, `page_order` `0..9`, `schema_json` `JSONB`, optimistic-lock `version >= 1`, unique `(application_id, page_name)` and deferrable `(application_id, page_order)`)
  - `schema_versions` (append-only snapshots of previous states; restoring creates a new version rather than rewriting history)
- **Global Cache (`pageSchemaCache`):** Keyed by page `UUID`, default capacity `4` (max `100`), labeled `Application / Page`.
- **Stale-Fill & Transaction Discipline:**
  - `PageSchemaService.getPage` is **not** `@Transactional`: on a miss, it captures `currentEpoch()`, loads from `PageSchemaReader` (`@Transactional(readOnly = true)`), sleeps `app.storage.delay-ms` outside any DB connection or cache lock, and inserts with `putIfEpoch`.
  - Updates/restores/deletes publish `PagesChangedEvent` and evict via `@TransactionalEventListener(phase = AFTER_COMMIT)` so rollbacks never evict the cache.
  - Response headers on `GET /api/schemas/{id}`: `X-Cache` (`HIT` or `MISS`), `X-DB-Millis`, `X-Simulated-Delay-Millis`.

## Setup & Run (Windows PowerShell)

### 1. Start PostgreSQL
```powershell
docker compose up -d --wait postgres
docker compose ps
```
Local PostgreSQL binds to `127.0.0.1:5432` (`schema_loader`, local-only defaults in `docker-compose.yml`).

### 2. Optional: Import Legacy `backend/data/blueprint.json`
```powershell
cd backend
.\mvnw spring-boot:run "-Dspring-boot.run.profiles=migrate-json"
```
Creates a `.bak-yyyyMMdd-HHmmss` backup if none exists, imports idempotently in one transaction, verifies JSON trees, and logs the legacy-to-UUID mapping table.

### 3. Start the Backend & Frontend
```powershell
cd backend
$env:GEMINI_API_KEY="YOUR_GEMINI_API_KEY"
$env:GEMINI_MODEL="gemini-3.5-flash-lite"
.\mvnw spring-boot:run
```
```powershell
cd frontend
npm install
npm run dev
```
Open `http://localhost:5173`. Vite proxies `/api/*` to `http://localhost:8080`.

### 4. Run Tests
```powershell
cd backend
.\mvnw clean test
```
```powershell
cd frontend
npm run build
npm run test:e2e
```

## Supabase Connection Checklist
- Copy JDBC URL, username, and password from **Supabase Dashboard → Project → Connect** (never commit credentials).
- Use the **session-mode pooler** for the Spring Boot app (`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, IPv4-friendly).
- Use a **direct or session-mode** connection for Flyway (`MIGRATION_DB_URL`, `MIGRATION_DB_USERNAME`, `MIGRATION_DB_PASSWORD`); **never** use transaction mode for Flyway.
- If transaction mode is ever used for the app pool, append `prepareThreshold=0` to the JDBC URL.
- Always require TLS (`sslmode=require`).
- Remove `public` from Supabase Data API exposed schemas (or disable the Data API); `V1__init.sql` already enables RLS and revokes `anon`/`authenticated` privileges.
- Connect as the table owner so Hibernate validation and Flyway migrations succeed.
- Note that Supabase Free projects pause after ~7 days of inactivity.
- Keep regular `pg_dump` backups before schema migrations.

## Documentation
- [How to Run](HOW_TO_RUN.md)
- [Architecture](docs/architecture.md)
- [API Documentation](docs/api-documentation.md)
- [Codebase Guide](docs/codebase-guide.md)
- [Testing Checklist](docs/testing-checklist.md)
- [PR Description Draft](docs/pr-description.md)
- [Postman Collection](postman/schema-loader-api.postman_collection.json)
