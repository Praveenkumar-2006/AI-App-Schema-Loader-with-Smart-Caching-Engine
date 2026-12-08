# AI App Schema Loader with Smart Caching Engine

A full-stack Java Spring Boot + React/Vite application that generates a validated 10-page application blueprint using Google Gemini, persists it to local JSON storage (`backend/data/blueprint.json`), simulates a 1,000 ms storage read delay, and accelerates repeated page reads through a custom thread-safe `HashMap` + hand-written `DoublyLinkedList` LRU cache.

---

## Tech Stack
- **Backend:** Java 21, Spring Boot 3.5.16, Maven Wrapper, Google Gen AI Java SDK (`com.google.genai:google-genai:2.6.0`)
- **Frontend:** React 19, Vite 8, Tailwind CSS 4 (plain JavaScript)
- **Persistence:** Local JSON file (`backend/data/blueprint.json`)
- **Cache:** Custom `LRUCache` (`HashMap<String, CacheNode>` + sentinel `DoublyLinkedList`, `ReentrantLock`)

---

## Setup & Run (Windows PowerShell)

### 1. Start the Backend
```powershell
cd backend
$env:GEMINI_API_KEY="YOUR_GEMINI_API_KEY"
$env:GEMINI_MODEL="gemini-3.5-flash-lite"
.\mvnw spring-boot:run
```
Backend runs on `http://localhost:8080`.

### 2. Start the Frontend
```powershell
cd frontend
npm install
npm run dev
```
Frontend runs on `http://localhost:5173` and proxies `/api/*` to `http://localhost:8080`.

### 3. Run Backend Tests
```powershell
cd backend
.\mvnw test
```

---

## Demo Script (Miss, Hit, Eviction, Resize, Edit + Invalidation)

```powershell
$base = "http://localhost:8080"

# 1. Generate a 10-page blueprint
Invoke-RestMethod -Uri "$base/api/blueprints/generate" -Method Post -ContentType "application/json" `
  -Body '{"prompt":"Generate a 10-page Hospital Management System. Include Patients, Doctors, Appointments, Billing, Departments, Staff, Pharmacy, Lab Reports, Admissions, and Dashboard. Give each page field definitions and realistic sample records. Return JSON matching the required schema."}'

# 2. Miss (~1,000 ms) vs Hit (instant)
Measure-Command { Invoke-RestMethod "$base/api/pages/patients" }   # Miss (~1 s)
Measure-Command { Invoke-RestMethod "$base/api/pages/patients" }   # Hit (< 20 ms)

# 3. Fill capacity 4 and trigger eviction
Invoke-RestMethod "$base/api/pages/doctors" | Out-Null
Invoke-RestMethod "$base/api/pages/appointments" | Out-Null
Invoke-RestMethod "$base/api/pages/billing" | Out-Null
Invoke-RestMethod "$base/api/pages/departments" | Out-Null       # Evicts LRU
Invoke-RestMethod "$base/api/cache/stats"
Invoke-RestMethod "$base/api/cache/pages"

# 4. Resize 4 -> 2 (evicts 2 oldest)
Invoke-RestMethod -Uri "$base/api/cache/capacity" -Method Put -ContentType "application/json" -Body '{"capacity":2}'
Invoke-RestMethod "$base/api/cache/pages"

# 5. Edit + Invalidation (persists first, then invalidates without incrementing evictions)
Invoke-RestMethod -Uri "$base/api/pages/departments" -Method Put -ContentType "application/json" `
  -Body '{"pageName":"Departments Updated","fields":[{"fieldName":"name","label":"Department Name","type":"text","required":true}]}'
Invoke-RestMethod "$base/api/cache/stats"
Measure-Command { Invoke-RestMethod "$base/api/pages/departments" } # Miss (~1 s), loads updated page
```

---

## Documentation
- [Architecture](file:///c:/Users/Admin/Desktop/AI-App-Schema-Loader/docs/architecture.md)
- [API Documentation](file:///c:/Users/Admin/Desktop/AI-App-Schema-Loader/docs/api-documentation.md)
- [Testing Checklist](file:///c:/Users/Admin/Desktop/AI-App-Schema-Loader/docs/testing-checklist.md)
- [Postman Collection](file:///c:/Users/Admin/Desktop/AI-App-Schema-Loader/postman/schema-loader-api.postman_collection.json)
