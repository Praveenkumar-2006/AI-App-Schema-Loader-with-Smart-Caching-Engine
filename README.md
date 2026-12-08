# AI App Schema Loader with Smart Caching Engine

A full-stack Java Spring Boot + React/Vite application that generates a validated 10-page application blueprint using Google Gemini, persists it to local JSON storage (`backend/data/blueprint.json`), simulates a 1,000 ms storage read delay, and accelerates repeated page reads through a custom thread-safe `HashMap` + `DoublyLinkedList` LRU cache.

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



## Documentation
- [Architecture](file:///c:/Users/Admin/Desktop/AI-App-Schema-Loader/docs/architecture.md)
- [API Documentation](file:///c:/Users/Admin/Desktop/AI-App-Schema-Loader/docs/api-documentation.md)
- [Testing Checklist](file:///c:/Users/Admin/Desktop/AI-App-Schema-Loader/docs/testing-checklist.md)
- [Postman Collection](file:///c:/Users/Admin/Desktop/AI-App-Schema-Loader/postman/schema-loader-api.postman_collection.json)
