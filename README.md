# AI App Schema Loader with Smart Caching Engine

A full-stack Java Spring Boot + React/Vite application that generates a validated 10-page application blueprint using Google Gemini, stores application schemas in PostgreSQL, simulates a 1,000 ms page-storage read delay, and accelerates repeated page reads through a custom thread-safe `HashMap` + `DoublyLinkedList` LRU cache.

## Tech Stack
- **Backend:** Java 21, Spring Boot 3.5.16, Spring Data JPA, Flyway, Maven Wrapper, Google Gen AI Java SDK
- **Frontend:** React 19, Vite 8, Tailwind CSS 4 (plain JavaScript)
- **Database:** PostgreSQL (Supabase PostgreSQL for managed deployment)
- **Cache:** Custom `LRUCache` (`HashMap` + sentinel `DoublyLinkedList`, `ReentrantLock`)

## Setup & Run (Windows PowerShell)

### 1. Start PostgreSQL
Install Docker Desktop, then from the repository root:

```powershell
docker compose up -d postgres
docker compose ps
```

The local development database is `schema_loader` on `localhost:5432`. Local-only credentials are declared in `docker-compose.yml`.

### 2. Start the Backend
```powershell
cd backend
$env:GEMINI_API_KEY="YOUR_GEMINI_API_KEY"
$env:GEMINI_MODEL="gemini-3.5-flash-lite"
.\mvnw spring-boot:run
```

Flyway applies database migrations automatically at startup. The backend runs at `http://localhost:8080`.

### 3. Start the Frontend
In a second terminal:

```powershell
cd frontend
npm install
npm run dev
```

Open `http://localhost:5173`. Vite proxies `/api/*` to `http://localhost:8080`.

### 4. Run Backend Tests
```powershell
cd backend
.\mvnw test
```

PostgreSQL integration tests use Testcontainers and are skipped automatically when Docker is unavailable.

### 5. Supabase configuration
For Supabase, copy the **session-mode pooler** JDBC URL, username and password from the project's Connect panel. Set `DB_URL`, `DB_USERNAME` and `DB_PASSWORD` in the backend process environment. Use a direct or session-mode connection for Flyway, never the transaction-mode pooler. Do not commit credentials.

## Important migration status
The initial PostgreSQL schema and Flyway migration are being introduced on the `feature/supabase-postgresql` branch. Existing JSON-backed services remain in place until the repository/service migration is implemented. Do not delete `backend/data/blueprint.json` until the importer and semantic data verification are complete.

## Documentation
- [How to Run](HOW_TO_RUN.md)
- [Architecture](docs/architecture.md)
- [API Documentation](docs/api-documentation.md)
- [Codebase Guide](docs/codebase-guide.md)
- [Testing Checklist](docs/testing-checklist.md)
- [Postman Collection](postman/schema-loader-api.postman_collection.json)
