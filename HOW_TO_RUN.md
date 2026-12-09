# How to Run — AI App Schema Loader with Smart Caching Engine

## Prerequisites
- Java JDK 21+
- Node.js 20+ and npm
- Docker Desktop (for local PostgreSQL and Testcontainers)
- Google Gemini API key from Google AI Studio

## 1. Start PostgreSQL (Terminal 1 — repository root)
```powershell
docker compose up -d --wait postgres
docker compose ps
```
PostgreSQL binds to `127.0.0.1:5432` and reports `healthy`.

## 2. Optional: One-Time Import of `backend/data/blueprint.json`
To import an existing legacy `backend/data/blueprint.json` into PostgreSQL (idempotent, creates a `.bak-*` copy if none exists, never deletes the source file):
```powershell
cd backend
.\mvnw spring-boot:run "-Dspring-boot.run.profiles=migrate-json"
```

## 3. Start the Backend (Terminal 2)
```powershell
cd backend
$env:GEMINI_API_KEY = "YOUR_GEMINI_API_KEY"
$env:GEMINI_MODEL = "gemini-3.5-flash-lite"
.\mvnw spring-boot:run
```
Spring Boot does **not** load `.env` files automatically; set variables in your shell environment. Flyway applies `V1__init.sql` automatically and Hibernate validates mappings (`ddl-auto=validate`).

## 4. Start the Frontend (Terminal 3)
```powershell
cd frontend
npm install
npm run dev
```
Open `http://localhost:5173`. Vite proxies `/api/*` to `http://localhost:8080`.

## 5. Run Tests
```powershell
# Backend (unit + @WebMvcTest + Testcontainers PostgreSQL)
cd backend
.\mvnw clean test

# Frontend build + Playwright E2E (requires backend running on 8080 with FRONTEND_ORIGIN=http://localhost:5174)
cd frontend
npm run build
npm run test:e2e
```

## 6. Stop Local Services & PostgreSQL
- `.\stop.bat` stops the backend (8080) and frontend (5173) windows while keeping PostgreSQL running.
- To stop PostgreSQL without deleting data: `docker compose stop postgres`
- To remove containers and volumes (destructive): `docker compose down -v`

## Supabase Connection Checklist
When deploying against Supabase PostgreSQL instead of local Docker:
1. Copy connection details from **Supabase Dashboard → Project → Connect** (placeholders only — never commit credentials):
   ```powershell
   $env:DB_URL = "jdbc:postgresql://<POOLER-HOST>:5432/postgres?sslmode=require"
   $env:DB_USERNAME = "postgres.<PROJECT-REF>"
   $env:DB_PASSWORD = "<DATABASE-PASSWORD>"
   ```
2. **Pooler modes:** Use the **session-mode pooler** for the application (IPv4-friendly). Use a **direct or session-mode** connection for Flyway (`MIGRATION_DB_URL`, `MIGRATION_DB_USERNAME`, `MIGRATION_DB_PASSWORD`) — **never** transaction mode for Flyway. If transaction mode is ever used for the app, add `prepareThreshold=0` to `DB_URL`.
3. **TLS:** Always include `sslmode=require`.
4. **Supabase Data API & RLS:** Remove `public` from the Data API exposed schemas (or disable the Data API). `V1__init.sql` already enables RLS on `applications`, `schemas`, and `schema_versions` and revokes privileges from `anon` and `authenticated`.
5. **Role:** Connect as the table owner.
6. **Operations:** Supabase Free tier projects pause after ~7 days of inactivity. Maintain regular `pg_dump` backups.
