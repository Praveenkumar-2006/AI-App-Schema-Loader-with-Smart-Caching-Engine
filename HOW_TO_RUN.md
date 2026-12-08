# How to Run — AI App Schema Loader with Smart Caching Engine

## Prerequisites
- Java JDK 21+
- Node.js 20+ and npm
- Docker Desktop (for local PostgreSQL and Testcontainers)
- Google Gemini API key from Google AI Studio

## 1. Start PostgreSQL (Terminal 1 — repository root)
```powershell
docker compose up -d postgres
docker compose ps
```

Wait until the PostgreSQL container reports healthy.

## 2. Start the Backend (Terminal 2)
```powershell
cd backend
$env:GEMINI_API_KEY = "YOUR_GEMINI_API_KEY"
$env:GEMINI_MODEL = "gemini-3.5-flash-lite"
.\mvnw spring-boot:run
```

The backend runs at `http://localhost:8080`. Flyway applies migrations automatically. During this first database phase, existing JSON-backed API services remain active; data access is migrated in a later phase.

### Supabase instead of local PostgreSQL
Set these environment variables before starting Spring Boot. Use the session-mode pooler values from Supabase Project > Connect:

```powershell
$env:DB_URL = "jdbc:postgresql://<POOLER-HOST>:5432/postgres?sslmode=require"
$env:DB_USERNAME = "postgres.<PROJECT-REF>"
$env:DB_PASSWORD = "<DATABASE-PASSWORD>"
```

Use direct or session-mode connection settings for Flyway. Do not use the transaction-mode pooler for Flyway. Never commit database credentials.

## 3. Start the Frontend (Terminal 3)
```powershell
cd frontend
npm install
npm run dev
```

Open `http://localhost:5173`. Vite proxies `/api/*` to `http://localhost:8080`.

## 4. Run Backend Tests
```powershell
cd backend
.\mvnw test
```

Testcontainers PostgreSQL tests are skipped if Docker is unavailable.

## 5. Stop local PostgreSQL
From the repository root:
```powershell
docker compose down
```

To delete the local database volume as well (destructive):
```powershell
docker compose down -v
```
