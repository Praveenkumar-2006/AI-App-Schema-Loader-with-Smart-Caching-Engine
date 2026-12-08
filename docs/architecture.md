# Architecture Overview

## Components
1. **AI Layer (`com.schema.loader.ai`):** `AIProvider` interface, `GeminiProvider` (using `com.google.genai:google-genai:2.6.0` with `application/json` response MIME type, markdown fence stripping, and max 2 retries on transient errors), `AIProviderManager`, and `GeminiPromptBuilder`.
2. **Validation Layer (`com.schema.loader.validation`):** `BlueprintValidator` and `PageValidator` enforce valid JSON, required root keys, exactly 10 unique pages, valid field definitions, and record key consistency.
3. **Storage Layer (`com.schema.loader.service.StorageService`):** Atomic temp-file write to `backend/data/blueprint.json` and simulated slow read (`1,000 ms` delay per actual read).
4. **Custom LRU Cache (`com.schema.loader.cache`):** Single Spring singleton `LRUCache` backed by `HashMap<String, CacheNode>` and a hand-written `DoublyLinkedList` with sentinel `head`/`tail` (`HEAD <-> MRU ... LRU <-> TAIL`), protected by `ReentrantLock`.
5. **Service & API Layer:** `PageService` checks `LRUCache` before applying the 1,000 ms storage delay and never holds the cache lock during the delay. `PUT /api/pages/{id}` persists to JSON first and invalidates the cache entry only on success (invalidation does not increment `evictions`).
6. **React + Vite Dashboard (`frontend/`):** `PromptInput`, `PageSidebar`, `PageViewer`, `PageEditor`, and `CacheInspector` (`CacheStatsCards`, `CachePageList`, `CacheSettings`).
