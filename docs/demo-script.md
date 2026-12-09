# 5-Minute Viva Demo Script

## Pre-Demo Checklist
1. Ensure Docker Desktop is running and start PostgreSQL:
   ```powershell
   docker compose up -d --wait postgres
   ```
2. Start backend + frontend (from repo root):
   ```powershell
   $env:GEMINI_API_KEY = "YOUR_GEMINI_API_KEY"
   .\start.bat
   ```
3. Open `http://localhost:5173` and keep browser DevTools → Network tab (or response badges) visible.

---

## Step-by-Step Walkthrough (~5 minutes)

### 1. Multi-Application Landing & Gemini Generation (~60s)
- **Action:** On **My Applications** (`#/`), point out the imported **Hospital Management System** card (`10 pages`). Click **+ Create Application**, enter Name `Clinic Demo`, Category `Healthcare`, Description `10-page outpatient clinic management system`, and click **Generate Application**.
- **Expected:** Form disables during generation; Gemini returns 10 validated pages; app opens `#/apps/<uuid>` with 10 pages in the sidebar. *(If `GEMINI_API_KEY` is not set, show the readable `503` error and open **Hospital Management System** instead.)*

### 2. Cache Misses (1,000 ms Delay) vs. Instant Cache Hit (~60s)
- **Action:** Click **Patients**, **Doctors**, and **Appointments** in the sidebar.
- **Expected:** Each first click shows the loading spinner and returns `X-Cache: MISS` with `DB ~10-50 ms · Delay ~1000 ms`. Cache Inspector shows `Misses: 3`, `Size / Capacity: 3 / 4`, and MRU → LRU order `Appointments`, `Doctors`, `Patients`.
- **Action:** Click **Patients** again.
- **Expected:** Returns immediately (`X-Cache: HIT`, `DB 0 ms · Delay 0 ms`). `Patients` moves to `MRU`, `Hits: 1`, `Hit Ratio: 25%`.

### 3. LRU Eviction at Capacity 4 & Capacity Resize (~45s)
- **Action:** Click **Billing** (4th page, fills `4 / 4`), then click **Departments** (5th page).
- **Expected:** Cache Inspector increments `Evictions: 1` and shows `Last Evicted: Hospital Management System / Doctors` (the LRU entry).
- **Action:** Set Cache Capacity to `2` and click **Apply**.
- **Expected:** `Size / Capacity` drops immediately to `2 / 2`, `Evictions` increments by `2`, and only the 2 MRU pages remain.

### 4. Edit, After-Commit Invalidation, Version History, Undo & Redo (~75s)
- **Action:** On **Patients**, click **Edit Page**, change title to `Patients Directory`, and click **Save Changes**.
- **Expected:** `v2` is saved; Cache Inspector evicts `Patients` without incrementing `Evictions`; next read is `X-Cache: MISS` with `Patients Directory`.
- **Action:** Click **Version History**, inspect `v1`, then click **Undo** in the page header.
- **Expected:** Live page becomes `v3` (`Patients`), `v2` (`Patients Directory`) appears in Version History, and **Redo** becomes enabled.
- **Action:** Click **Redo**.
- **Expected:** Live page becomes `v4` (`Patients Directory`) — append-only history (`v1`, `v2`, `v3` snapshots all preserved).

### 5. Global Shared Cache Across Applications & PostgreSQL Inspection (~60s)
- **Action:** Return to **My Applications**, open a second application, and load one of its pages.
- **Expected:** Cache Inspector shows entries from **both** applications labeled `Application / Page` in the single global cache.
- **Action:** In terminal, inspect PostgreSQL directly:
  ```powershell
  docker exec schema-loader-postgres psql -U postgres -d schema_loader -c "SELECT name, (SELECT count(*) FROM schemas s WHERE s.application_id = a.id) AS pages FROM applications a;"
  docker exec schema-loader-postgres psql -U postgres -d schema_loader -c "SELECT page_order, page_name, version FROM schemas ORDER BY page_order LIMIT 10;"
  docker exec schema-loader-postgres psql -U postgres -d schema_loader -c "SELECT version_number, page_name, change_summary FROM schema_versions ORDER BY version_number DESC LIMIT 5;"
  ```
- **Expected:** Shows normalized `applications`, `schemas` (`page_order` `0..9`), and append-only `schema_versions`.
