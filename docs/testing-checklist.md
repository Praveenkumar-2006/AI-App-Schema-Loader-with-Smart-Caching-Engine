# Testing and Acceptance Checklist

Status legend:
- **PASS**: Directly verified via automated unit tests (`.\mvnw test`, 40/40) and/or live HTTP API runs against Spring Boot.
- **PARTIAL (Build + API verified; live browser click-through not run)**: Frontend built cleanly (`vite build`, 0 errors) and backing APIs were verified live, but interactive browser DOM click-through was not executed in a browser session.

---

## 1. Gemini and Blueprint Generation
- [x] **PASS** — Gemini API key is read from the backend environment (`GEMINI_API_KEY` in `application.properties` / `GeminiConfig`).
- [x] **PASS** — API key is not exposed in frontend code (verified in `frontend/src/*` and `frontend/.env.example`).
- [ ] **PARTIAL** — Prompt can be submitted from the UI (`PromptInput.jsx` wired to `POST /api/blueprints/generate`; Vite build passed; live browser click-through not run).
- [x] **PASS** — Gemini returns parseable JSON (`POST /api/blueprints/generate` live call succeeded with `gemini-3.5-flash-lite`).
- [x] **PASS** — Exactly 10 distinct pages are generated (verified in `backend/data/blueprint.json` and `BlueprintValidatorTest`).
- [x] **PASS** — Every page has a unique page ID (verified in `backend/data/blueprint.json` and `BlueprintValidatorTest`).
- [x] **PASS** — Every page contains fields and sample records (verified in `backend/data/blueprint.json`).
- [x] **PASS** — Java validation rejects invalid output (`BlueprintValidatorTest`: 11/11 passed).
- [x] **PASS** — Invalid generation does not overwrite the last valid blueprint (`BlueprintValidatorTest.generateAndSave_invalidAiOutput_doesNotOverwriteExistingBlueprint`).
- [x] **PASS** — The blueprint is saved and can be loaded again (`POST /api/blueprints/generate` + `GET /api/blueprints`).

## 2. Storage and Viewer
- [ ] **PARTIAL** — Sidebar displays all 10 pages (`PageSidebar.jsx` built; `GET /api/pages` verified returning 10 pages; live browser click-through not run).
- [ ] **PARTIAL** — Selecting a page calls the page API (`usePages.selectPage` wired to `GET /api/pages/{id}`; live browser click-through not run).
- [ ] **PARTIAL** — Loading spinner appears during the request (`LoadingSpinner.jsx` rendered when `loadingPage` is true; live browser click-through not run).
- [ ] **PARTIAL** — Page fields and records render correctly (`PageViewer.jsx` built cleanly; live browser click-through not run).
- [x] **PASS** — Every actual storage read incurs the 1,000 ms delay (`StorageServiceTest` + live `GET /api/pages/{id}` misses took `1004–1240 ms`).
- [x] **PASS** — Cache hits do not incur the delay (live `GET /api/pages/patients` hit returned in `3 ms`; `PageServiceTest`).
- [x] **PASS** — Unknown page IDs return 404 (live `GET /api/pages/unknown-id` returned `404 Not Found`; `PageServiceTest`).

## 3. LRU Cache
- [x] **PASS** — Default capacity is 4 (`LRUCacheTest.statsWithZeroRequests_returnsZeroHitRatio` + live `GET /api/cache/stats`).
- [x] **PASS** — Cache hit returns the stored page (`LRUCacheTest`, `PageServiceTest`, live demo).
- [x] **PASS** — Cache miss reads storage and inserts the page (`PageServiceTest`, live demo).
- [x] **PASS** — Repeated access moves the existing node to MRU (`LRUCacheTest`, live demo).
- [x] **PASS** — Duplicate entries are not created (`LRUCacheTest.putExistingKey_updatesValueAndMovesToMruWithoutDuplicate`).
- [x] **PASS** — Full cache evicts the LRU page (`LRUCacheTest.evictionOrder_evictsLeastRecentlyUsedFirst`, live demo evicted `Doctors`).
- [x] **PASS** — HashMap and linked list remain consistent (`LRUCacheTest` invariants).
- [x] **PASS** — One shared cache instance is used (`AppConfig.lruCache` Spring singleton).
- [x] **PASS** — Concurrent operations do not corrupt cache state (`LRUCacheTest.concurrentAccess_maintainsMapAndListConsistency` with 12 threads).

## 4. Editing and Invalidation
- [x] **PASS** — Cached page edits persist to JSON (live `PUT /api/pages/patients` + `PageServiceTest`).
- [x] **PASS** — Successful edits invalidate the old cache entry (`currentSize` dropped to `0` after `PUT`).
- [x] **PASS** — The next request loads the updated page (live `GET /api/pages/patients` returned `Patients Directory`).
- [x] **PASS** — Editing an uncached page succeeds (live `PUT /api/pages/dashboard` + `PageServiceTest.updatePage_uncachedPage_succeedsAndPersists`).
- [x] **PASS** — Failed storage writes do not invalidate the old cache entry (`PageServiceTest.updatePage_whenSaveFails_leavesCacheEntryIntact`).
- [x] **PASS** — Invalidation does not increment the eviction counter (live `evictions: 0` after `PUT`, `LRUCacheTest`, `PageServiceTest`).

## 5. Resizing and Inspector
- [ ] **PARTIAL** — Capacity can be changed from the UI (`CacheSettings.jsx` wired to `PUT /api/cache/capacity`; live browser click-through not run).
- [x] **PASS** — Shrinking capacity immediately evicts oldest entries (live `PUT /api/cache/capacity {"capacity":2}` evicted `Appointments` and `Billing`; `LRUCacheTest.resizeDown_evictsOldestEntriesFirstAndCountsEvictions`).
- [x] **PASS** — Hit and miss counters are correct (`LRUCacheTest`, live `GET /api/cache/stats`).
- [x] **PASS** — Hit ratio is calculated correctly (`LRUCacheTest.hitRatio_isRoundedToTwoDecimals`, live demo `16.67` and `50.0`).
- [x] **PASS** — Total evictions are displayed (`GET /api/cache/stats` + `CacheStatsCards.jsx`).
- [x] **PASS** — Last evicted page is displayed (`GET /api/cache/stats` + `CacheStatsCards.jsx`).
- [x] **PASS** — Cached pages are displayed in MRU-to-LRU order (`GET /api/cache/pages` + `CachePageList.jsx`).
- [x] **PASS** — Current cache size never exceeds configured capacity (`LRUCacheTest` invariants).

## 6. Optional TTL
- [ ] **NOT IMPLEMENTED (per prompt)** — 30-second TTL is deferred unless explicitly requested after M5.
