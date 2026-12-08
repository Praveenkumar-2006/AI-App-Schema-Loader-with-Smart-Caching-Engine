# AI App Schema Loader with Smart Caching Engine
## Architecture, Technology Stack, File Structure, and Implementation Plan

**Document type:** Project architecture and implementation handover  
**Project:** AI App Schema Loader with Smart Caching Engine  
**Backend:** Java + Spring Boot  
**Frontend:** React + Vite + Tailwind CSS  
**AI provider:** Google Gemini API  
**Persistence:** Local JSON file  
**Caching:** Custom in-memory LRU cache using `HashMap` + manually implemented Doubly Linked List

---

## 1. Project Overview

### 1.1 Objective

Build a mini web application that accepts a plain-English description of an application, uses Google Gemini to generate a structured blueprint containing exactly 10 distinct pages, stores that blueprint, and displays the pages through a web-based app viewer.

The backend simulates slow storage by adding a 1,000 ms delay to actual storage reads. A custom in-memory Least Recently Used (LRU) cache is placed between the API layer and storage so that repeated page requests can be served quickly.

The application also supports editing page schemas, invalidating stale cache entries, changing cache capacity from the UI, and monitoring cache behavior through a live inspector.

### 1.2 Main capabilities

1. Generate a 10-page application blueprint from a natural-language prompt.
2. Validate and persist the generated JSON blueprint.
3. List pages and retrieve an individual page by ID.
4. Simulate slow storage reads with a 1,000 ms delay.
5. Cache frequently accessed pages using a custom LRU implementation.
6. Edit page details and invalidate the corresponding cache entry.
7. Resize cache capacity dynamically.
8. Display cache hits, misses, hit ratio, evictions, last evicted page, and MRU-to-LRU ordering.

### 1.3 Core constraints

- Use Java and Spring Boot for the backend.
- Use React + Vite for the frontend.
- Use Tailwind CSS for styling.
- Use the Google Gemini API for AI blueprint generation.
- Do not use Python.
- Store the initial blueprint in a local JSON file.
- Implement LRU eviction using Java `HashMap` and a custom Doubly Linked List.
- Do not use Redis, Memcached, third-party caching libraries, or `LinkedHashMap` for eviction ordering.
- Default cache capacity is 4 pages.
- Apply the artificial 1,000 ms delay only when a real storage read occurs.
- The generated blueprint must contain exactly 10 distinct pages.
- Implement required functionality before optional TTL support.

---

## 2. Technology Stack

| Layer | Technology | Responsibility |
|---|---|---|
| Frontend | React | Component-based user interface |
| Frontend tooling | Vite | Development server and build tooling |
| Styling | Tailwind CSS | Responsive UI styling |
| Frontend language | JavaScript (or TypeScript if the team explicitly selects it) | UI logic and API integration |
| Backend | Java | Backend implementation language |
| Backend framework | Spring Boot | REST APIs, dependency injection, services |
| AI provider | Google Gemini API | Generate the application blueprint |
| Java AI SDK | Google Gen AI Java SDK (`com.google.genai`) | Call Gemini from Java |
| Data format | JSON | Blueprint and page schema format |
| Initial persistence | Local JSON file | Store the generated blueprint |
| Cache lookup | Java `HashMap` | Average O(1) key-to-node lookup |
| Cache ordering | Custom Doubly Linked List | Track MRU and LRU order |
| API testing | Postman | Verify REST endpoints |
| Version control | Git + GitHub | Source control and team collaboration |
| IDE | IntelliJ IDEA / VS Code | Backend and frontend development |

### 2.1 Gemini model configuration

Use Gemini through the Google Gen AI Java SDK. Keep the model name configurable rather than scattering it through the code. The initially proposed model is `gemini-2.5-flash`; verify model availability and account quota in Google AI Studio before implementation.

Example Maven dependency (confirm the current stable SDK version before locking the project dependency):

```xml
<dependency>
    <groupId>com.google.genai</groupId>
    <artifactId>google-genai</artifactId>
    <version>2.6.0</version>
</dependency>
```

### 2.2 API key security

1. Create an API key in [Google AI Studio](https://aistudio.google.com/apikey).
2. Store it in an environment variable named `GEMINI_API_KEY`.
3. Read it only from the Spring Boot backend.
4. Never put the Gemini API key in React code, frontend environment variables exposed to the browser, source control, or committed configuration files.
5. Add `.env`, local secrets, and machine-specific configuration to `.gitignore` where applicable.

Example environment variables:

```properties
GEMINI_API_KEY=${GEMINI_API_KEY}
GEMINI_MODEL=${GEMINI_MODEL:gemini-2.5-flash}
```

The exact Spring configuration mechanism can be selected during setup. Do not commit a real API key.

---

## 3. High-Level Architecture

```text
                         USER
                           |
                           v
                 REACT + VITE FRONTEND
        +-------------------------------------------+
        | Prompt Generator                          |
        | 10-page Sidebar                           |
        | Page Viewer                               |
        | Page Editor                               |
        | Cache Inspector                           |
        | Cache Capacity Control                    |
        +-------------------------------------------+
                           |
                           | HTTP / JSON
                           v
                 JAVA SPRING BOOT BACKEND
        +-------------------------------------------+
        | REST Controllers                          |
        | Blueprint Service                         |
        | Page Service                              |
        | Storage Service                           |
        | Cache Manager / LRU Cache                 |
        +-------------------------------------------+
                |              |              |
                v              v              v
          GEMINI API      CUSTOM LRU       JSON FILE
          GeminiProvider  HashMap + DLL    blueprint.json
                |              |              |
                v              |              |
          10-page JSON          +<-------------+
          response               Storage reads
                                 delayed by 1 sec
```

### 3.1 Main backend responsibilities

- **Controllers:** Receive HTTP requests, validate request shapes, and return appropriate HTTP responses.
- **BlueprintService:** Coordinate prompt handling, Gemini generation, JSON parsing, validation, and persistence.
- **GeminiProvider:** Communicate with the Gemini API.
- **PageService:** Retrieve and update pages while coordinating cache and storage operations.
- **StorageService:** Read and write the local JSON blueprint.
- **LRUCache:** Store page objects in memory and maintain recency order.
- **CacheController / CacheService:** Expose cache statistics, current cached pages, capacity changes, and optional clear operations.

### 3.2 Request flow: Generate a blueprint

```text
User enters a prompt
        |
        v
React Prompt Generator
        |
        | POST /api/blueprints/generate
        v
BlueprintController
        |
        v
BlueprintService
        |
        v
GeminiProvider
        |
        | Prompt + required JSON schema/instructions
        v
Google Gemini API
        |
        | Generated response
        v
Parse JSON and validate
        |
        +---- Invalid --> Return a useful error
        |
        v
Verify exactly 10 unique pages
        |
        v
Save data/blueprint.json
        |
        v
Return blueprint to React
```

### 3.3 Request flow: Retrieve a page

```text
User selects a page in the sidebar
        |
        v
React calls GET /api/pages/{id}
        |
        v
PageController
        |
        v
PageService
        |
        v
LRUCache.get(pageId)
        |
        +---- CACHE HIT ----------------------+
        |                                     |
        | Move existing node to MRU           |
        | Return cached page immediately      |
        | No storage delay                    |
        |                                     |
        +---- CACHE MISS                      |
                    |                         |
                    v                         |
             Wait 1,000 ms                    |
                    |                         |
                    v                         |
             StorageService                   |
                    |                         |
                    v                         |
             Read blueprint.json             |
                    |                         |
                    v                         |
             Find requested page              |
                    |                         |
                    v                         |
             LRUCache.put(pageId, page)        |
                    |                         |
                    v                         |
             Evict LRU if cache is full        |
                    |                         |
                    +-------------------------+
                              |
                              v
                        Return JSON
                              |
                              v
                       Render in React
```

**Important:** Check the cache before applying the artificial delay. The delay belongs to actual storage reads, not to cache hits.

### 3.4 Request flow: Edit and invalidate

```text
User edits a page
        |
        v
React sends PUT /api/pages/{id}
        |
        v
PageController
        |
        v
PageService validates update
        |
        v
StorageService persists updated blueprint
        |
        +---- Persistence fails --> Return error; keep cache unchanged
        |
        v
LRUCache.invalidate(pageId)
        |
        v
Return successful update response
        |
        v
Next page request is a cache miss
        |
        v
Read updated page from storage and cache it
```

Storage must be updated successfully before invalidating the cache. Intentional invalidation must not increment the eviction counter.

---

## 4. Recommended Backend File Structure

```text
AI-App-Schema-Loader/
|
+-- backend/
|   |
|   +-- pom.xml
|   +-- README.md
|   +-- data/
|   |   +-- blueprint.json
|   |
|   +-- src/
|       +-- main/
|       |   +-- java/
|       |   |   +-- com/
|       |   |       +-- schema/
|       |   |           +-- loader/
|       |   |               |
|       |   |               +-- SchemaLoaderApplication.java
|       |   |               |
|       |   |               +-- config/
|       |   |               |   +-- AppConfig.java
|       |   |               |   +-- GeminiConfig.java
|       |   |               |   +-- CorsConfig.java
|       |   |               |
|       |   |               +-- controller/
|       |   |               |   +-- BlueprintController.java
|       |   |               |   +-- PageController.java
|       |   |               |   +-- CacheController.java
|       |   |               |
|       |   |               +-- service/
|       |   |               |   +-- BlueprintService.java
|       |   |               |   +-- PageService.java
|       |   |               |   +-- StorageService.java
|       |   |               |   +-- CacheService.java
|       |   |               |
|       |   |               +-- ai/
|       |   |               |   +-- AIProvider.java
|       |   |               |   +-- GeminiProvider.java
|       |   |               |   +-- AIProviderManager.java
|       |   |               |   +-- GeminiPromptBuilder.java
|       |   |               |
|       |   |               +-- cache/
|       |   |               |   +-- CacheNode.java
|       |   |               |   +-- DoublyLinkedList.java
|       |   |               |   +-- LRUCache.java
|       |   |               |   +-- CacheStats.java
|       |   |               |
|       |   |               +-- model/
|       |   |               |   +-- Blueprint.java
|       |   |               |   +-- Page.java
|       |   |               |   +-- FieldDefinition.java
|       |   |               |
|       |   |               +-- dto/
|       |   |               |   +-- GenerateBlueprintRequest.java
|       |   |               |   +-- UpdatePageRequest.java
|       |   |               |   +-- CacheCapacityRequest.java
|       |   |               |   +-- CacheStatsResponse.java
|       |   |               |   +-- ApiErrorResponse.java
|       |   |               |
|       |   |               +-- exception/
|       |   |               |   +-- GlobalExceptionHandler.java
|       |   |               |   +-- PageNotFoundException.java
|       |   |               |   +-- BlueprintValidationException.java
|       |   |               |
|       |   |               +-- validation/
|       |   |                   +-- BlueprintValidator.java
|       |   |                   +-- PageValidator.java
|       |   |
|       |   +-- resources/
|       |       +-- application.properties
|       |
|       +-- test/
|           +-- java/
|               +-- com/
|                   +-- schema/
|                       +-- loader/
|                           +-- ai/
|                           |   +-- GeminiProviderTest.java
|                           |   +-- BlueprintValidatorTest.java
|                           |
|                           +-- cache/
|                           |   +-- LRUCacheTest.java
|                           |   +-- DoublyLinkedListTest.java
|                           |
|                           +-- service/
|                               +-- PageServiceTest.java
|                               +-- StorageServiceTest.java
|
+-- frontend/
|   |
|   +-- package.json
|   +-- vite.config.js
|   +-- index.html
|   +-- .env.example
|   |
|   +-- src/
|       +-- components/
|       |   +-- PromptInput.jsx
|       |   +-- PageSidebar.jsx
|       |   +-- PageViewer.jsx
|       |   +-- PageEditor.jsx
|       |   +-- CacheInspector.jsx
|       |   +-- CacheStatsCards.jsx
|       |   +-- CachePageList.jsx
|       |   +-- CacheSettings.jsx
|       |   +-- LoadingSpinner.jsx
|       |   +-- ErrorMessage.jsx
|       |
|       +-- pages/
|       |   +-- Dashboard.jsx
|       |
|       +-- services/
|       |   +-- api.js
|       |   +-- blueprintService.js
|       |   +-- pageService.js
|       |   +-- cacheService.js
|       |
|       +-- hooks/
|       |   +-- useBlueprint.js
|       |   +-- usePages.js
|       |   +-- useCacheStats.js
|       |
|       +-- utils/
|       |   +-- formatters.js
|       |
|       +-- App.jsx
|       +-- main.jsx
|       +-- index.css
|
+-- docs/
|   +-- architecture.md
|   +-- api-documentation.md
|   +-- testing-checklist.md
|
+-- postman/
|   +-- schema-loader-api.postman_collection.json
|
+-- .gitignore
+-- README.md
```

### 4.1 Backend package responsibilities

| Package | Responsibility |
|---|---|
| `config` | Spring configuration, Gemini setup, CORS |
| `controller` | REST API endpoints |
| `service` | Application logic and coordination |
| `ai` | Gemini integration and prompt construction |
| `cache` | Custom LRU data structures and statistics |
| `model` | Core application data models |
| `dto` | API request and response objects |
| `exception` | Centralized error handling |
| `validation` | Blueprint and page validation |

The structure is a recommended organization. The team may combine small classes where appropriate, but should keep AI, storage, cache, and API responsibilities separate.

---

## 5. Recommended Frontend Structure and UI

The frontend is a React dashboard with four principal areas.

### 5.1 Prompt Generator

**Component:** `PromptInput.jsx`

Responsibilities:

- Accept a plain-English application description.
- Submit the prompt to the backend.
- Show a loading state during Gemini generation.
- Display API, validation, and network errors.
- Display the generated blueprint after successful validation.

Example prompt:

> Generate a 10-page Hospital Management System. Include Patients, Doctors, Appointments, Billing, Departments, Staff, Pharmacy, Lab Reports, Admissions, and Dashboard. Give each page field definitions and realistic sample records. Return JSON matching the required schema.

### 5.2 Application Viewer

**Components:** `PageSidebar.jsx`, `PageViewer.jsx`

Responsibilities:

- Display all 10 pages in a sidebar.
- Fetch the selected page by its stable page ID.
- Show a loading spinner while the request is in progress.
- Display page title, field definitions, and sample records.
- Handle page-not-found and network errors.

### 5.3 Page Editor

**Component:** `PageEditor.jsx`

Responsibilities:

- Edit a page title.
- Add, modify, or remove field definitions.
- Submit updates to the backend.
- Show save success or failure.
- Refresh the selected page and cache inspector after an update.

### 5.4 Cache Inspector

**Components:** `CacheInspector.jsx`, `CacheStatsCards.jsx`, `CachePageList.jsx`, `CacheSettings.jsx`

Display:

- Total cache hits.
- Total cache misses.
- Hit ratio as a percentage.
- Total evictions.
- Most recently evicted page.
- Current cache size.
- Configured cache capacity.
- Cached pages in MRU-to-LRU order.
- Cache capacity input/control.

A refresh-after-action approach is sufficient initially. WebSockets are not required.

---

## 6. Gemini AI Integration Design

### 6.1 Responsibility boundary

Gemini is responsible only for generating the application blueprint.

Gemini does not:

- Fetch individual pages from storage.
- Implement or control the LRU cache.
- Decide which cache entry to evict.
- Apply the artificial storage delay.
- Track cache statistics.
- Persist page edits.

These responsibilities remain in the Java backend.

### 6.2 AI provider abstraction

Keep the AI provider behind an interface so that the application is not tightly coupled to Gemini.

```java
public interface AIProvider {
    String generateBlueprint(String prompt);
}
```

The Gemini implementation:

```java
public class GeminiProvider implements AIProvider {
    @Override
    public String generateBlueprint(String prompt) {
        // Send prompt to Gemini using the Google Gen AI Java SDK.
        // Return the generated response text.
        // Handle API and provider errors.
    }
}
```

`AIProviderManager` selects the configured provider. For the initial release, configure Gemini as the active provider. Other providers are not required unless the team later chooses to add them.

### 6.3 Blueprint generation and validation

The backend should instruct Gemini to return a JSON object with:

- `appName`
- `description`
- `pages`
- Exactly 10 page objects
- Unique `pageId` values
- `pageName`
- `fields`
- `records`

The response must be parsed and validated by Java before it is saved.

Validation rules:

1. The response must be valid JSON.
2. The root object must match the agreed blueprint structure.
3. There must be exactly 10 pages.
4. Every page must have a non-empty, unique `pageId`.
5. Every page must have a non-empty `pageName`.
6. Every page must have field definitions.
7. Every page must have a records array.
8. Sample records should use field names consistent with the page's field definitions.
9. Invalid output must not overwrite the last valid blueprint.

Do not rely only on prompt wording to enforce JSON correctness. Validate the result in Java.

### 6.4 Suggested generation prompt

```text
You are an application schema generator.

Generate a complete application blueprint based on the user's
application description.

Requirements:
1. Generate exactly 10 distinct pages.
2. Give every page a unique, stable pageId.
3. Give every page a pageName.
4. Include field definitions for every page.
5. Include realistic sample records for every page.
6. Use consistent field names between fields and records.
7. Return only one valid JSON object.
8. Do not include Markdown fences or explanatory text.
9. Follow the agreed JSON schema exactly.

User application description:
{{USER_PROMPT}}
```

### 6.5 Error handling

Handle:

- Missing or invalid API key.
- Unsupported or unavailable model.
- Rate limits and quota exhaustion.
- Network timeouts.
- Provider errors.
- Empty or malformed model output.
- JSON parsing errors.
- Validation failures.

Use bounded retries only for transient errors. Do not retry indefinitely. Do not silently save malformed output.

---

## 7. JSON Blueprint Design

Use one consistent schema across Gemini output, Java models, local storage, API responses, and React rendering.

Example:

```json
{
  "appName": "Hospital Management System",
  "description": "A sample hospital management application",
  "pages": [
    {
      "pageId": "patients",
      "pageName": "Patients",
      "fields": [
        {
          "fieldName": "patientId",
          "label": "Patient ID",
          "type": "number",
          "required": true
        },
        {
          "fieldName": "name",
          "label": "Name",
          "type": "text",
          "required": true
        },
        {
          "fieldName": "age",
          "label": "Age",
          "type": "number",
          "required": false
        }
      ],
      "records": [
        {
          "patientId": 101,
          "name": "Arun",
          "age": 25
        }
      ]
    }
  ]
}
```

The example shows one page for readability. The actual generated blueprint must contain exactly 10 distinct pages.

### 7.1 Java model mapping

Suggested model responsibilities:

- `Blueprint`: application name, description, and page list.
- `Page`: page ID, page name, field definitions, and sample records.
- `FieldDefinition`: field name, label, type, and required flag.

Sample records can be represented as flexible key-value objects so that different generated pages can have different record structures.

---

## 8. Custom LRU Cache Design

### 8.1 Required data structures

Use:

1. `HashMap<String, CacheNode>` for average O(1) page lookup.
2. A custom Doubly Linked List for tracking access order.
3. `CacheNode` to store the key, page value, and previous/next pointers.

Do not use `LinkedHashMap` or a third-party cache library to manage eviction ordering.

### 8.2 Cache node

```java
class CacheNode {
    String key;
    Page value;
    CacheNode prev;
    CacheNode next;
}
```

### 8.3 List ordering

```text
HEAD <-> MRU <-> ... <-> LRU <-> TAIL
```

Use sentinel head and tail nodes.

- Insert a new node immediately after `head`.
- Move an accessed node immediately after `head`.
- Remove the node immediately before `tail` when evicting.
- Remove the corresponding map entry whenever a node is removed.

### 8.4 Cache operations

| Operation | Behavior | Expected complexity |
|---|---|---|
| `get(key)` | Find node, move it to MRU, return value | O(1) average |
| `put(key, value)` | Insert/update and evict if required | O(1) average |
| `remove(key)` | Remove node and map entry | O(1) average |
| `invalidate(key)` | Remove stale entry if present | O(1) average |
| `resize(capacity)` | Evict until within new capacity | O(k), where k is number of evictions |
| `getPages()` | Return MRU-to-LRU list | O(n) |
| `clear()` | Remove all entries | O(n) |

### 8.5 Cache behavior

**Cache hit:**

- Find the page in the map.
- Move its existing node to MRU.
- Increment hits.
- Return the cached page.
- Do not read storage or wait 1,000 ms.

**Cache miss:**

- Increment misses.
- Wait 1,000 ms before the actual storage read.
- Read the page from the JSON file.
- Return 404 if it does not exist.
- Insert a found page into the cache.
- Evict the LRU entry if capacity is exceeded.

**Duplicate access:**

- Reuse the existing node.
- Move it to MRU.
- Never create a duplicate cache entry.

### 8.6 Cache statistics

Track:

```text
hits
misses
evictions
lastEvictedPage
capacity
currentSize
```

Hit ratio:

```text
hitRatio = hits / (hits + misses) * 100
```

If there are no requests, return `0`.

Intentional invalidation is not an eviction. Capacity-based removal counts as an eviction.

### 8.7 Dynamic resizing

Default capacity: 4.

If the user changes capacity from 4 to 2:

```text
Before:
MRU -> P4 -> P3 -> P2 -> P1 -> LRU

After:
MRU -> P4 -> P3 -> LRU

Evicted:
P2, P1
```

Validate the requested capacity. After setting the new capacity, repeatedly evict the LRU entry until the cache size is within the limit.

### 8.8 Thread safety

The cache is shared across requests. Protect compound map and linked-list operations using synchronized methods or a suitable lock. Keep the map and linked list consistent during concurrent access.

---

## 9. Storage and Artificial Delay

`StorageService` reads and updates `data/blueprint.json`.

Requirements:

- Add a 1,000 ms artificial delay to every actual backend storage read.
- Do not delay cache hits.
- Do not cache missing pages.
- Return a proper 404 for unknown page IDs.
- Persist edits before invalidating cached entries.
- Handle file read/write failures cleanly.

Suggested fetch logic:

```text
fetchPage(pageId):
    page = cache.get(pageId)

    if page exists:
        return page

    wait 1000 milliseconds
    blueprint = storage.readBlueprint()
    page = find page by pageId

    if page does not exist:
        return not found

    cache.put(pageId, page)
    return page
```

**Implementation detail:** If the storage design reads the entire JSON file for each page lookup, the delay should be applied once per actual file read. If the team later introduces a different storage abstraction, define clearly what counts as a storage read and apply the delay consistently.

For a small demonstration, a blocking delay is acceptable, though it occupies a request thread. A non-blocking implementation is optional and should be added only if the team can test it correctly.

---

## 10. REST API Design

| Method | Endpoint | Purpose |
|---|---|---|
| POST | `/api/blueprints/generate` | Generate a blueprint from a prompt |
| GET | `/api/blueprints` | Get blueprint metadata or full blueprint |
| GET | `/api/pages` | List page metadata for the sidebar |
| GET | `/api/pages/{id}` | Retrieve a page through the cache |
| PUT | `/api/pages/{id}` | Update a page and invalidate its cache entry |
| GET | `/api/cache/stats` | Retrieve cache counters and capacity |
| GET | `/api/cache/pages` | Retrieve cached pages in MRU-to-LRU order |
| PUT | `/api/cache/capacity` | Change cache capacity |

### 10.1 Generate request

`POST /api/blueprints/generate`

```json
{
  "prompt": "Generate a 10-page Hospital Management System"
}
```

Successful response: the validated blueprint JSON.

### 10.2 Capacity request

`PUT /api/cache/capacity`

```json
{
  "capacity": 2
}
```

### 10.3 Cache statistics response

`GET /api/cache/stats`

```json
{
  "capacity": 4,
  "currentSize": 3,
  "hits": 8,
  "misses": 5,
  "totalRequests": 13,
  "hitRatio": 61.54,
  "evictions": 2,
  "lastEvictedPage": "Billing"
}
```

### 10.4 Cached pages response

`GET /api/cache/pages`

```json
{
  "pages": [
    {
      "pageId": "patients",
      "pageName": "Patients",
      "position": "MRU"
    },
    {
      "pageId": "billing",
      "pageName": "Billing",
      "position": "LRU"
    }
  ]
}
```

These are proposed API contracts. Keep frontend and backend request/response shapes synchronized.

---

## 11. Implementation Plan

Build in milestones. Complete and test each milestone before moving to the next. The original five-day plan is a target roadmap, not a guarantee of completion time.

### Day 1: Project setup and Gemini blueprint generation

**Backend tasks**

1. Create the Spring Boot project.
2. Add required dependencies.
3. Create the package structure.
4. Configure the Gemini API key through an environment variable.
5. Add the Google Gen AI Java SDK.
6. Create `AIProvider.java`.
7. Implement `GeminiProvider.java`.
8. Create `GeminiPromptBuilder.java`.
9. Create the blueprint model classes.
10. Implement JSON parsing and validation.
11. Implement `POST /api/blueprints/generate`.
12. Save the validated blueprint to `data/blueprint.json`.

**Frontend tasks**

1. Create the React + Vite project.
2. Configure Tailwind CSS.
3. Create the dashboard layout.
4. Build the prompt input component.
5. Connect the frontend to the generation API.
6. Add loading and error states.

**Deliverable:** A valid, saved blueprint containing exactly 10 distinct pages.

### Day 2: JSON storage and application viewer

**Backend tasks**

1. Implement `StorageService`.
2. Implement page listing.
3. Implement page-by-ID retrieval.
4. Add the 1,000 ms storage-read delay.
5. Return appropriate 404 and error responses.
6. Add the required page API endpoints.

**Frontend tasks**

1. Build the page sidebar.
2. Build the page viewer.
3. Display page fields and sample records.
4. Add loading indicators.
5. Add error handling.
6. Verify all 10 pages can be selected and displayed.

**Deliverable:** A working 10-page application viewer without caching.

### Day 3: Custom LRU data structures

**Backend tasks**

1. Implement `CacheNode`.
2. Implement the custom `DoublyLinkedList`.
3. Implement `HashMap` key-to-node lookup.
4. Implement `get`.
5. Implement `put`.
6. Implement move-to-MRU.
7. Implement LRU eviction.
8. Implement invalidation and removal.
9. Implement unit tests for cache operations.
10. Verify duplicate access does not create duplicate entries.

**Deliverable:** An independently tested custom LRU cache.

### Day 4: Cache integration and dynamic resizing

**Backend tasks**

1. Create one shared LRU cache instance.
2. Integrate it into `PageService`.
3. Check the cache before reading storage.
4. Ensure hits return without the artificial delay.
5. Ensure misses perform the delayed storage read.
6. Insert found pages into the cache.
7. Evict LRU when capacity is exceeded.
8. Implement the cache capacity API.
9. Implement cache statistics.
10. Implement MRU-to-LRU inspection API.
11. Add thread-safety protection.

**Frontend tasks**

1. Build cache statistics cards.
2. Build the cached page list.
3. Build the capacity control.
4. Refresh cache information after page requests.

**Deliverable:** Working cache integration, eviction, statistics, and configurable capacity.

### Day 5: Editing, invalidation, testing, and documentation

**Backend tasks**

1. Implement page update validation.
2. Implement the page update API.
3. Persist changes to JSON.
4. Invalidate the page only after successful persistence.
5. Ensure editing an uncached page works.
6. Verify failed writes preserve the existing cache entry.
7. Verify invalidation does not count as eviction.

**Frontend tasks**

1. Build the page editor.
2. Add editable title and field controls.
3. Connect the editor to the update API.
4. Display save success and failure states.
5. Refresh page and cache information after edits.

**Final tasks**

1. Run backend unit tests.
2. Run frontend integration tests.
3. Test all required edge cases.
4. Verify all API endpoints using Postman.
5. Prepare README and API documentation.
6. Capture screenshots or record a demo.

**Deliverable:** Complete working project with editing, invalidation, cache inspection, and documentation.

### Optional stretch goal: 30-second TTL

Implement only after all required functionality works.

- Store an expiration timestamp for each cache entry.
- Check expiry on access.
- Remove expired entries.
- Fetch expired pages from storage after the required delay.
- Reinsert refreshed pages.
- Test interactions between TTL and LRU ordering.

---

## 12. Testing and Acceptance Checklist

### 12.1 Gemini and blueprint generation

- [ ] Gemini API key is read from the backend environment.
- [ ] API key is not exposed in frontend code.
- [ ] Prompt can be submitted from the UI.
- [ ] Gemini returns parseable JSON.
- [ ] Exactly 10 distinct pages are generated.
- [ ] Every page has a unique page ID.
- [ ] Every page contains fields and sample records.
- [ ] Java validation rejects invalid output.
- [ ] Invalid generation does not overwrite the last valid blueprint.
- [ ] The blueprint is saved and can be loaded again.

### 12.2 Storage and viewer

- [ ] Sidebar displays all 10 pages.
- [ ] Selecting a page calls the page API.
- [ ] Loading spinner appears during the request.
- [ ] Page fields and records render correctly.
- [ ] Every actual storage read incurs the 1,000 ms delay.
- [ ] Cache hits do not incur the delay.
- [ ] Unknown page IDs return 404.

### 12.3 LRU cache

- [ ] Default capacity is 4.
- [ ] Cache hit returns the stored page.
- [ ] Cache miss reads storage and inserts the page.
- [ ] Repeated access moves the existing node to MRU.
- [ ] Duplicate entries are not created.
- [ ] Full cache evicts the LRU page.
- [ ] HashMap and linked list remain consistent.
- [ ] One shared cache instance is used.
- [ ] Concurrent operations do not corrupt cache state.

### 12.4 Editing and invalidation

- [ ] Cached page edits persist to JSON.
- [ ] Successful edits invalidate the old cache entry.
- [ ] The next request loads the updated page.
- [ ] Editing an uncached page succeeds.
- [ ] Failed storage writes do not invalidate the old cache entry.
- [ ] Invalidation does not increment the eviction counter.

### 12.5 Resizing and inspector

- [ ] Capacity can be changed from the UI.
- [ ] Shrinking capacity immediately evicts oldest entries.
- [ ] Hit and miss counters are correct.
- [ ] Hit ratio is calculated correctly.
- [ ] Total evictions are displayed.
- [ ] Last evicted page is displayed.
- [ ] Cached pages are displayed in MRU-to-LRU order.
- [ ] Current cache size never exceeds configured capacity.

### 12.6 Optional TTL

- [ ] Entries expire after 30 seconds.
- [ ] Expired entries are removed and reloaded.
- [ ] TTL and LRU ordering work together.

---

## 13. Development and Execution

### 13.1 Prerequisites

Install:

- A compatible Java JDK (select and standardize the project version).
- Maven, or use the Maven wrapper generated by Spring Initializr.
- Node.js and npm.
- Git.
- IntelliJ IDEA or VS Code.
- Postman.
- A Gemini API key from Google AI Studio.

### 13.2 Start the backend

From the backend directory, set the environment variable and run Spring Boot.

Windows PowerShell:

```powershell
$env:GEMINI_API_KEY="YOUR_API_KEY"
$env:GEMINI_MODEL="gemini-2.5-flash"
.\mvnw spring-boot:run
```

If Maven is installed globally:

```powershell
mvn spring-boot:run
```

Do not paste a real API key into source code or commit it to GitHub.

### 13.3 Start the frontend

From the frontend directory:

```bash
npm install
npm run dev
```

Configure the frontend API base URL to point to the Spring Boot backend. Keep frontend configuration limited to non-secret values such as the backend URL.

---

## 14. Git and Repository Organization

Recommended repository layout:

```text
AI-App-Schema-Loader/
├── backend/
├── frontend/
├── docs/
├── postman/
├── .gitignore
└── README.md
```

Suggested `.gitignore` entries:

```gitignore
# Java / Maven
backend/target/

# Node
frontend/node_modules/
frontend/dist/

# Secrets and local environment
.env
.env.*
!.env.example
application-local.properties

# IDE
.idea/
.vscode/

# Logs
*.log
```

The team should commit example configuration files, not real secrets or private API keys.

---

## 15. Final Deliverables

The completed repository should include:

1. React + Vite frontend.
2. Java Spring Boot backend.
3. Gemini API integration.
4. Valid 10-page JSON blueprint.
5. JSON storage service.
6. Custom HashMap + Doubly Linked List LRU cache.
7. Configurable cache capacity.
8. Page editing and cache invalidation.
9. Cache statistics and inspector UI.
10. Unit tests for LRU operations and edge cases.
11. Postman collection.
12. README with setup and execution steps.
13. Architecture and API documentation.
14. Screenshots or a short demonstration recording.

---

## 16. Critical Engineering Decisions

1. **Gemini is only the blueprint generator.** The cache and storage behavior are implemented independently in Java.
2. **Validate AI output.** A prompt is not a substitute for server-side JSON and schema validation.
3. **Keep the API key private.** All Gemini requests must go through Spring Boot.
4. **Check cache before storage.** Otherwise the artificial delay would defeat the purpose of caching.
5. **Use a custom Doubly Linked List.** `HashMap` is allowed for lookup, but `LinkedHashMap` must not manage eviction order.
6. **Persist before invalidating.** Do not discard a valid cached page if the storage update fails.
7. **Keep one cache instance.** Creating a cache per request would make the cache ineffective.
8. **Protect shared cache state.** Map and linked-list changes must be atomic.
9. **Build incrementally.** Complete the viewer before integrating the LRU cache.
10. **Do not assume implementation is complete.** Track actual progress using the acceptance checklist.

---

## 17. Current Project Baseline

This document defines the intended architecture and implementation plan. It does not claim that the application has already been implemented.

The first implementation milestone is:

1. Create the repository and project folders.
2. Set up React + Vite and Spring Boot.
3. Configure Gemini securely.
4. Finalize the JSON blueprint schema.
5. Implement and test generation of exactly 10 pages.
6. Save the first valid blueprint.

After that, proceed to storage and the viewer, then the custom LRU cache, and finally editing and cache inspection.
