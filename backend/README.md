# Backend — AI App Schema Loader

Spring Boot 3.5.16 backend for generating, validating, persisting, caching, and editing 10-page application blueprints.

## Environment Variables
- `GEMINI_API_KEY` (required for `/api/blueprints/generate`)
- `GEMINI_MODEL` (optional, default `gemini-3.5-flash-lite`)
- `FRONTEND_ORIGIN` (optional, default `http://localhost:5173`)

## Run
```powershell
$env:GEMINI_API_KEY="YOUR_GEMINI_API_KEY"
.\mvnw spring-boot:run
```

## Test
```powershell
.\mvnw test
```
