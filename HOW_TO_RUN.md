# How to Run — AI App Schema Loader with Smart Caching Engine

## Prerequisites
- **Java JDK 21+** (on this machine: `C:\Program Files\Java\jdk-27.0.1.1`)
- **Node.js 20+** and **npm** (on this machine: `C:\Program Files\nodejs`)
- **Google Gemini API Key** from [Google AI Studio](https://aistudio.google.com/apikey)

---

## 1. Start the Backend (Terminal 1 — Windows PowerShell)

```powershell
cd c:\Users\Admin\Desktop\AI-App-Schema-Loader\backend

# Ensure JAVA_HOME and Path are set if not configured globally
$env:JAVA_HOME = "C:\Program Files\Java\jdk-27.0.1.1"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"

# Set your Gemini API key (never commit this key)
$env:GEMINI_API_KEY = "YOUR_GEMINI_API_KEY"
$env:GEMINI_MODEL = "gemini-3.5-flash-lite"

# Run Spring Boot
.\mvnw spring-boot:run
```

The backend API will be running at `http://localhost:8080`.

---

## 2. Start the Frontend (Terminal 2 — Windows PowerShell)

```powershell
cd c:\Users\Admin\Desktop\AI-App-Schema-Loader\frontend

# Ensure Node.js is in Path if not configured globally
$env:Path = "C:\Program Files\nodejs;$env:Path"

npm install
npm run dev
```

Open **`http://localhost:5173`** in your browser. Vite automatically proxies `/api/*` requests to `http://localhost:8080`.

---

## 3. Quick Feature Walkthrough in the UI
1. **Generate Blueprint:** Enter an app description in the top prompt box (or use the pre-filled Hospital Management System prompt) and click **Generate Blueprint**. This validates and saves 10 distinct pages to `backend/data/blueprint.json`.
2. **Cache Miss (~1,000 ms):** Click any page in the left sidebar. Notice the spinner and `~1000 ms` response badge, plus `Misses` incrementing in the **Cache Inspector** on the right.
3. **Cache Hit (Instant):** Click the same page again (after clicking another page). Notice the `< 20 ms` response badge and the page moving to **MRU** in the Cache Inspector.
4. **LRU Eviction (Default Capacity = 4):** Click 5 different pages. On the 5th page, the **LRU** entry is evicted and `Last Evicted` updates.
5. **Change Cache Capacity (Backend):** Edit `app.cache.default-capacity` in `backend/src/main/resources/application.properties` (and restart backend), or call `PUT http://localhost:8080/api/cache/capacity` with `{"capacity": 2}` to resize at runtime.
6. **Edit & Invalidation:** Click **Edit Page**, change the title or fields, and click **Save Changes**. The update is persisted to JSON first and the old cache entry is invalidated without incrementing `Evictions`.

---

## 4. Run Backend Unit Tests

```powershell
cd c:\Users\Admin\Desktop\AI-App-Schema-Loader\backend
$env:JAVA_HOME = "C:\Program Files\Java\jdk-27.0.1.1"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
.\mvnw test
```
