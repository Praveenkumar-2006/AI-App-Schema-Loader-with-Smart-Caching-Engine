# Complete Codebase Guide — AI App Schema Loader with Smart Caching Engine

This document explains every folder, file, and source code module in the repository so you can understand how the backend, custom LRU cache, Gemini integration, and React frontend work together.

---

## Architecture & Request Flows (PostgreSQL + Global LRU Cache)

1. **Generate Application (`POST /api/applications/generate`):**
   `CreateApplicationModal.jsx` → `ApplicationController` → `BlueprintGenerationService` (non-transactional: checks duplicate name `409`, calls `AIProviderManager` → `GeminiProvider`, validates 10 distinct pages via `BlueprintValidator` + `BlueprintMapper`) → `BlueprintPersistenceService.saveApplicationWithPages` (single `@Transactional` insert of `applications` + 10 `schemas` rows with `pageKey` and `page_order` `0..9`).
2. **Fetch Page (`GET /api/schemas/{id}`):**
   `PageSidebar.jsx` → `PageSchemaController` → `PageSchemaService.getPage(UUID)`:
   - Checks global `pageSchemaCache` (`LRUCache<UUID, CachedPage>`, default capacity `4`, `ReentrantLock`). On **hit**, returns immediately (`X-Cache: HIT`, `X-DB-Millis: 0`, `X-Simulated-Delay-Millis: 0`).
   - On **miss**, captures `currentEpoch()`, loads from `PageSchemaReader.loadPage(id)` (`@Transactional(readOnly = true)` so the JDBC connection is released before sleeping), sleeps `app.storage.delay-ms` (`1,000 ms`), and inserts via `putIfEpoch(id, page, epoch)` (`X-Cache: MISS`).
3. **Edit / Restore Page (`PUT /api/schemas/{id}`, `POST /api/schemas/{id}/versions/{n}/restore`):**
   `PageEditor.jsx` / `VersionHistoryPanel.jsx` → `PageSchemaController` → `PageSchemaWriter` (`@Transactional`): checks optimistic lock `version` (`409` on mismatch), validates (`422`), inserts an append-only `PageSchemaVersionEntity` snapshot of the previous state, saves the updated `PageSchemaEntity`, touches parent `applications.updated_at`, and publishes `PagesChangedEvent` → `CacheInvalidationListener` (`@TransactionalEventListener(phase = AFTER_COMMIT)`) calls `pageSchemaCache.invalidateAll(...)`.
4. **One-Time JSON Importer (`--spring.profiles.active=migrate-json`):**
   `BlueprintJsonImporter` backs up `backend/data/blueprint.json` to `blueprint.json.bak-yyyyMMdd-HHmmss`, skips idempotently if the application name already exists, persists in one transaction, verifies JSON trees, and logs the legacy-to-UUID mapping table.
5. **Inspect / Resize Cache (`GET /api/cache/stats`, `GET /api/cache/pages`, `PUT /api/cache/capacity`):**
   `CacheController` → `CacheService` → `pageSchemaCache` (`LRUCache<UUID, CachedPage>`).

---

## 1. Backend Configuration & Entry Point

### `backend/pom.xml`
Defines Java 21, Spring Boot `3.5.16`, `spring-boot-starter-web`, `spring-boot-starter-validation`, `com.google.genai:google-genai:2.6.0`, and `spring-boot-starter-test`.

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>3.5.16</version>
        <relativePath/>
    </parent>

    <groupId>com.schema</groupId>
    <artifactId>schema-loader</artifactId>
    <version>0.1.0</version>
    <name>AI App Schema Loader</name>
    <description>AI App Schema Loader with Smart Caching Engine</description>

    <properties>
        <java.version>21</java.version>
        <google-genai.version>2.6.0</google-genai.version>
    </properties>

    <dependencies>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-validation</artifactId>
        </dependency>
        <dependency>
            <groupId>com.google.genai</groupId>
            <artifactId>google-genai</artifactId>
            <version>${google-genai.version}</version>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
    </dependencies>

    <build>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
            </plugin>
        </plugins>
    </build>
</project>
```

### `backend/src/main/resources/application.properties`
Configures server port (`8080`), JSON storage path (`data/blueprint.json`), `1000` ms read delay, default cache capacity (`4`), CORS origin, and environment-backed Gemini settings.

```properties
spring.application.name=schema-loader
server.port=8080

# Storage
app.storage.blueprint-path=data/blueprint.json
app.storage.delay-ms=1000

# Cache (used in M3/M4)
app.cache.default-capacity=4
app.cache.max-capacity=100

# CORS (Vite dev origin only)
app.cors.allowed-origin=${FRONTEND_ORIGIN:http://localhost:5173}

# Gemini AI configuration (API key must come from environment variable GEMINI_API_KEY)
app.ai.gemini.api-key=${GEMINI_API_KEY:}
app.ai.gemini.model=${GEMINI_MODEL:gemini-3.5-flash-lite}
app.ai.gemini.max-retries=2
```

### `backend/src/main/java/com/schema/loader/SchemaLoaderApplication.java`
Spring Boot main class.

```java
package com.schema.loader;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class SchemaLoaderApplication {

    public static void main(String[] args) {
        SpringApplication.run(SchemaLoaderApplication.class, args);
    }
}
```

### `backend/src/main/java/com/schema/loader/config/AppConfig.java`
Registers the shared Jackson `ObjectMapper` (with `JavaTimeModule` for `Instant` timestamps) and the **single shared `LRUCache` Spring singleton**.

```java
package com.schema.loader.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.schema.loader.cache.LRUCache;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AppConfig {

    @Bean
    public ObjectMapper objectMapper() {
        return new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .enable(SerializationFeature.INDENT_OUTPUT);
    }

    @Bean
    public LRUCache lruCache(
            @Value("${app.cache.default-capacity:4}") int defaultCapacity,
            @Value("${app.cache.max-capacity:100}") int maxCapacity) {
        return new LRUCache(defaultCapacity, maxCapacity);
    }
}
```

### `backend/src/main/java/com/schema/loader/config/GeminiConfig.java`
Reads `GEMINI_API_KEY`, `GEMINI_MODEL`, and retry settings from Spring properties and builds the `com.google.genai.Client` only when a key is present.

```java
package com.schema.loader.config;

import com.google.genai.Client;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

@Configuration
public class GeminiConfig {

    @Value("${app.ai.gemini.api-key:}")
    private String apiKey;

    @Value("${app.ai.gemini.model:gemini-3.5-flash-lite}")
    private String model;

    @Value("${app.ai.gemini.max-retries:2}")
    private int maxRetries;

    public Client createClient() {
        if (!StringUtils.hasText(apiKey)) {
            return null;
        }
        return Client.builder()
                .apiKey(apiKey.trim())
                .build();
    }

    public String getModel() {
        return model;
    }

    public int getMaxRetries() {
        return maxRetries;
    }

    public boolean isApiKeyConfigured() {
        return StringUtils.hasText(apiKey);
    }
}
```

### `backend/src/main/java/com/schema/loader/config/CorsConfig.java`
Allows `/api/**` requests only from the configured Vite dev origin (`http://localhost:5173`).

```java
package com.schema.loader.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class CorsConfig implements WebMvcConfigurer {

    @Value("${app.cors.allowed-origin:http://localhost:5173}")
    private String allowedOrigin;

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(allowedOrigin)
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*");
    }
}
```

---

## 2. Data Models (`model/`)

### `backend/src/main/java/com/schema/loader/model/Blueprint.java`
Root schema object representing an application with `appName`, `description`, and `pages` (10 pages).

```java
package com.schema.loader.model;

import java.util.List;

public class Blueprint {

    private String appName;
    private String description;
    private List<Page> pages;

    public Blueprint() {
    }

    public Blueprint(String appName, String description, List<Page> pages) {
        this.appName = appName;
        this.description = description;
        this.pages = pages;
    }

    public String getAppName() {
        return appName;
    }

    public void setAppName(String appName) {
        this.appName = appName;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public List<Page> getPages() {
        return pages;
    }

    public void setPages(List<Page> pages) {
        this.pages = pages;
    }
}
```

### `backend/src/main/java/com/schema/loader/model/Page.java`
Represents a single application page with `pageId`, `pageName`, `fields`, and flexible `records` maps.

```java
package com.schema.loader.model;

import java.util.List;
import java.util.Map;

public class Page {

    private String pageId;
    private String pageName;
    private List<FieldDefinition> fields;
    private List<Map<String, Object>> records;

    public Page() {
    }

    public Page(String pageId, String pageName, List<FieldDefinition> fields, List<Map<String, Object>> records) {
        this.pageId = pageId;
        this.pageName = pageName;
        this.fields = fields;
        this.records = records;
    }

    public String getPageId() {
        return pageId;
    }

    public void setPageId(String pageId) {
        this.pageId = pageId;
    }

    public String getPageName() {
        return pageName;
    }

    public void setPageName(String pageName) {
        this.pageName = pageName;
    }

    public List<FieldDefinition> getFields() {
        return fields;
    }

    public void setFields(List<FieldDefinition> fields) {
        this.fields = fields;
    }

    public List<Map<String, Object>> getRecords() {
        return records;
    }

    public void setRecords(List<Map<String, Object>> records) {
        this.records = records;
    }
}
```

### `backend/src/main/java/com/schema/loader/model/FieldDefinition.java`
Represents a field schema (`fieldName`, `label`, `type`, `required`). Uses `@JsonIgnoreProperties(ignoreUnknown = true)` so extra metadata from LLM output does not break deserialization.

```java
package com.schema.loader.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public class FieldDefinition {

    private String fieldName;
    private String label;
    private String type;
    private Boolean required;

    public FieldDefinition() {
    }

    public FieldDefinition(String fieldName, String label, String type, Boolean required) {
        this.fieldName = fieldName;
        this.label = label;
        this.type = type;
        this.required = required;
    }

    public String getFieldName() {
        return fieldName;
    }

    public void setFieldName(String fieldName) {
        this.fieldName = fieldName;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public Boolean getRequired() {
        return required;
    }

    public void setRequired(Boolean required) {
        this.required = required;
    }
}
```

---

## 3. Request & Response DTOs (`dto/`)

### `GenerateBlueprintRequest.java`
```java
package com.schema.loader.dto;

import jakarta.validation.constraints.NotBlank;

public class GenerateBlueprintRequest {

    @NotBlank(message = "Prompt must not be blank")
    private String prompt;

    public GenerateBlueprintRequest() {
    }

    public GenerateBlueprintRequest(String prompt) {
        this.prompt = prompt;
    }

    public String getPrompt() {
        return prompt;
    }

    public void setPrompt(String prompt) {
        this.prompt = prompt;
    }
}
```

### `UpdatePageRequest.java`
```java
package com.schema.loader.dto;

import com.schema.loader.model.FieldDefinition;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;
import java.util.Map;

public class UpdatePageRequest {

    @NotBlank(message = "pageName must not be blank")
    private String pageName;

    @NotEmpty(message = "fields must contain at least 1 field")
    private List<FieldDefinition> fields;

    private List<Map<String, Object>> records;

    public UpdatePageRequest() {
    }

    public UpdatePageRequest(String pageName, List<FieldDefinition> fields, List<Map<String, Object>> records) {
        this.pageName = pageName;
        this.fields = fields;
        this.records = records;
    }

    public String getPageName() {
        return pageName;
    }

    public void setPageName(String pageName) {
        this.pageName = pageName;
    }

    public List<FieldDefinition> getFields() {
        return fields;
    }

    public void setFields(List<FieldDefinition> fields) {
        this.fields = fields;
    }

    public List<Map<String, Object>> getRecords() {
        return records;
    }

    public void setRecords(List<Map<String, Object>> records) {
        this.records = records;
    }
}
```

### `PageSummary.java`
```java
package com.schema.loader.dto;

public record PageSummary(String pageId, String pageName) {
}
```

### `CacheCapacityRequest.java`
```java
package com.schema.loader.dto;

import jakarta.validation.constraints.NotNull;

public class CacheCapacityRequest {

    @NotNull(message = "capacity must not be null")
    private Integer capacity;

    public CacheCapacityRequest() {
    }

    public CacheCapacityRequest(Integer capacity) {
        this.capacity = capacity;
    }

    public Integer getCapacity() {
        return capacity;
    }

    public void setCapacity(Integer capacity) {
        this.capacity = capacity;
    }
}
```

### `CacheStatsResponse.java`
```java
package com.schema.loader.dto;

import com.schema.loader.cache.CacheStats;

public record CacheStatsResponse(
        int capacity,
        int currentSize,
        long hits,
        long misses,
        long totalRequests,
        double hitRatio,
        long evictions,
        String lastEvictedPage
) {
    public static CacheStatsResponse from(CacheStats stats) {
        return new CacheStatsResponse(
                stats.capacity(),
                stats.currentSize(),
                stats.hits(),
                stats.misses(),
                stats.totalRequests(),
                stats.hitRatio(),
                stats.evictions(),
                stats.lastEvictedPage()
        );
    }
}
```

### `CachePagesResponse.java`
```java
package com.schema.loader.dto;

import java.util.List;

public record CachePagesResponse(List<CachePageEntry> pages) {

    public record CachePageEntry(String pageId, String pageName, String position) {
    }
}
```

### `ApiErrorResponse.java`
```java
package com.schema.loader.dto;

import java.time.Instant;

public class ApiErrorResponse {

    private Instant timestamp;
    private int status;
    private String error;
    private String message;
    private String path;

    public ApiErrorResponse() {
    }

    public ApiErrorResponse(Instant timestamp, int status, String error, String message, String path) {
        this.timestamp = timestamp;
        this.status = status;
        this.error = error;
        this.message = message;
        this.path = path;
    }

    public Instant getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(Instant timestamp) {
        this.timestamp = timestamp;
    }

    public int getStatus() {
        return status;
    }

    public void setStatus(int status) {
        this.status = status;
    }

    public String getError() {
        return error;
    }

    public void setError(String error) {
        this.error = error;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }
}
```

---

## 4. Exception Handling (`exception/`)

- `PageNotFoundException`: Thrown when `blueprint.json` or a requested `pageId` does not exist (`404`).
- `BlueprintValidationException`: Holds a list of validation errors (`400`).
- `AIProviderException`: Wraps Gemini failures with `502` or `503`.
- `StorageException`: Wraps file I/O errors (`500`).
- `GlobalExceptionHandler`: Maps all exceptions to `ApiErrorResponse`.

### `GlobalExceptionHandler.java`
```java
package com.schema.loader.exception;

import com.schema.loader.dto.ApiErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(PageNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handlePageNotFound(
            PageNotFoundException ex,
            HttpServletRequest request) {
        return buildError(HttpStatus.NOT_FOUND, ex.getMessage(), request);
    }

    @ExceptionHandler(BlueprintValidationException.class)
    public ResponseEntity<ApiErrorResponse> handleBlueprintValidation(
            BlueprintValidationException ex,
            HttpServletRequest request) {
        return buildError(HttpStatus.BAD_REQUEST, ex.getMessage(), request);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiErrorResponse> handleIllegalArgument(
            IllegalArgumentException ex,
            HttpServletRequest request) {
        return buildError(HttpStatus.BAD_REQUEST, ex.getMessage(), request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex,
            HttpServletRequest request) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(err -> err.getField() + ": " + err.getDefaultMessage())
                .collect(Collectors.joining("; "));
        if (message.isBlank()) {
            message = "Invalid request payload";
        }
        return buildError(HttpStatus.BAD_REQUEST, message, request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleUnreadableJson(
            HttpMessageNotReadableException ex,
            HttpServletRequest request) {
        return buildError(HttpStatus.BAD_REQUEST, "Malformed JSON request body", request);
    }

    @ExceptionHandler(AIProviderException.class)
    public ResponseEntity<ApiErrorResponse> handleAIProviderError(
            AIProviderException ex,
            HttpServletRequest request) {
        return buildError(ex.getStatus(), ex.getMessage(), request);
    }

    @ExceptionHandler(StorageException.class)
    public ResponseEntity<ApiErrorResponse> handleStorageError(
            StorageException ex,
            HttpServletRequest request) {
        return buildError(HttpStatus.INTERNAL_SERVER_ERROR, ex.getMessage(), request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleGenericError(
            Exception ex,
            HttpServletRequest request) {
        return buildError(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected server error", request);
    }

    private ResponseEntity<ApiErrorResponse> buildError(
            HttpStatus status,
            String message,
            HttpServletRequest request) {
        ApiErrorResponse body = new ApiErrorResponse(
                Instant.now(),
                status.value(),
                status.getReasonPhrase(),
                message,
                request.getRequestURI()
        );
        return ResponseEntity.status(status).body(body);
    }
}
```

---

## 5. AI Integration Layer (`ai/`)

### `AIProvider.java` & `AIProviderManager.java`
Decouples blueprint generation from Gemini so another provider could be swapped in.

```java
package com.schema.loader.ai;

public interface AIProvider {
    String generateBlueprint(String prompt);
}
```

```java
package com.schema.loader.ai;

import org.springframework.stereotype.Component;

@Component
public class AIProviderManager {

    private final AIProvider activeProvider;

    public AIProviderManager(GeminiProvider geminiProvider) {
        this.activeProvider = geminiProvider;
    }

    public AIProvider getActiveProvider() {
        return activeProvider;
    }
}
```

### `GeminiPromptBuilder.java`
Constructs the structured JSON prompt instructing Gemini to generate exactly 10 distinct pages with consistent field names and sample records.

```java
package com.schema.loader.ai;

import org.springframework.stereotype.Component;

@Component
public class GeminiPromptBuilder {

    public String buildBlueprintPrompt(String userPrompt) {
        return """
                You are an application schema generator.

                Generate a complete application blueprint based on the user's application description.

                Requirements:
                1. Generate EXACTLY 10 distinct pages.
                2. Give every page a unique, stable kebab-case or snake_case pageId (e.g. "patients", "lab_reports").
                3. Give every page a non-empty pageName.
                4. Include at least 1 field definition for every page. Each field object must have ONLY: "fieldName", "label", "type" ("text", "number", "date", "boolean", "email", or "select"), and "required" (boolean).
                5. Include 3 to 5 realistic sample records per page.
                6. Every record object must use keys that match the page's fieldName values.
                7. Return ONLY one valid JSON object. Do not include Markdown fences or explanatory text.

                Required JSON schema:
                {
                  "appName": "string",
                  "description": "string",
                  "pages": [
                    {
                      "pageId": "string",
                      "pageName": "string",
                      "fields": [
                        {
                          "fieldName": "string",
                          "label": "string",
                          "type": "text|number|date|boolean|email|select",
                          "required": true
                        }
                      ],
                      "records": [
                        {
                          "<fieldName>": "value"
                        }
                      ]
                    }
                  ]
                }

                User application description:
                %s
                """.formatted(userPrompt == null ? "" : userPrompt.trim());
    }
}
```

### `GeminiProvider.java`
Calls `client.models.generateContent(...)` with `responseMimeType("application/json")`, strips markdown fences if present, normalizes model names, and performs bounded retries (max 2) only for transient errors.

```java
package com.schema.loader.ai;

import com.google.genai.Client;
import com.google.genai.errors.ApiException;
import com.google.genai.types.GenerateContentConfig;
import com.google.genai.types.GenerateContentResponse;
import com.schema.loader.config.GeminiConfig;
import com.schema.loader.exception.AIProviderException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
public class GeminiProvider implements AIProvider {

    private final Client client;
    private final String model;
    private final int maxRetries;
    private final GeminiPromptBuilder promptBuilder;

    @Autowired
    public GeminiProvider(GeminiConfig config, GeminiPromptBuilder promptBuilder) {
        this(config.createClient(), config.getModel(), config.getMaxRetries(), promptBuilder);
    }

    public GeminiProvider(Client client, String model, int maxRetries, GeminiPromptBuilder promptBuilder) {
        this.client = client;
        this.model = normalizeModelName(model);
        this.maxRetries = Math.max(0, Math.min(maxRetries, 2));
        this.promptBuilder = promptBuilder;
    }

    private static String normalizeModelName(String model) {
        if (model == null) {
            return "gemini-3.5-flash-lite";
        }
        String trimmed = model.trim();
        if (trimmed.isEmpty()) {
            return "gemini-3.5-flash-lite";
        }
        return trimmed.toLowerCase().replace(' ', '-');
    }

    @Override
    public String generateBlueprint(String prompt) {
        if (client == null) {
            throw new AIProviderException(
                    "GEMINI_API_KEY is not configured on the backend",
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        }

        String fullPrompt = promptBuilder.buildBlueprintPrompt(prompt);
        GenerateContentConfig config = GenerateContentConfig.builder()
                .responseMimeType("application/json")
                .candidateCount(1)
                .build();

        int attempts = 0;
        while (true) {
            attempts++;
            try {
                GenerateContentResponse response = client.models.generateContent(model, fullPrompt, config);
                String rawText = response != null ? response.text() : null;
                if (!StringUtils.hasText(rawText)) {
                    throw new AIProviderException(
                            "Gemini returned an empty response",
                            HttpStatus.BAD_GATEWAY
                    );
                }
                return stripMarkdownFences(rawText);
            } catch (AIProviderException ex) {
                throw ex;
            } catch (ApiException ex) {
                if (isTransientStatus(ex.code()) && attempts <= maxRetries) {
                    continue;
                }
                throw mapApiException(ex);
            } catch (Exception ex) {
                if (isTransientException(ex) && attempts <= maxRetries) {
                    continue;
                }
                throw new AIProviderException(
                        "Failed to communicate with Gemini API: " + ex.getMessage(),
                        HttpStatus.BAD_GATEWAY,
                        ex
                );
            }
        }
    }

    static String stripMarkdownFences(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("```")) {
            int firstNewline = trimmed.indexOf('\n');
            if (firstNewline != -1) {
                trimmed = trimmed.substring(firstNewline + 1);
            } else {
                trimmed = trimmed.replaceFirst("^```[a-zA-Z]*", "");
            }
            if (trimmed.endsWith("```")) {
                trimmed = trimmed.substring(0, trimmed.length() - 3);
            }
        }
        return trimmed.trim();
    }

    private boolean isTransientStatus(int code) {
        return code == 429 || code == 500 || code == 502 || code == 503 || code == 504;
    }

    private boolean isTransientException(Exception ex) {
        String msg = ex.getMessage();
        if (msg == null) {
            return false;
        }
        String lower = msg.toLowerCase();
        return lower.contains("timeout") || lower.contains("timed out") || lower.contains("temporarily");
    }

    private AIProviderException mapApiException(ApiException ex) {
        int code = ex.code();
        if (code == 401 || code == 403) {
            return new AIProviderException(
                    "Gemini API authentication failed (check GEMINI_API_KEY)",
                    HttpStatus.SERVICE_UNAVAILABLE,
                    ex
            );
        }
        if (code == 404) {
            return new AIProviderException(
                    "Configured Gemini model '" + model + "' is unavailable",
                    HttpStatus.SERVICE_UNAVAILABLE,
                    ex
            );
        }
        if (code == 429) {
            return new AIProviderException(
                    "Gemini API quota or rate limit exceeded",
                    HttpStatus.SERVICE_UNAVAILABLE,
                    ex
            );
        }
        return new AIProviderException(
                "Gemini API error (" + code + "): " + ex.message(),
                HttpStatus.BAD_GATEWAY,
                ex
        );
    }
}
```

---

## 6. Validation Layer (`validation/`)

### `PageValidator.java`
Validates a single `Page`: `pageId` format, `pageName`, non-empty `fields` with unique `fieldName`s and allowed `type`s, and `records` key consistency.

```java
package com.schema.loader.validation;

import com.schema.loader.model.FieldDefinition;
import com.schema.loader.model.Page;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@Component
public class PageValidator {

    private static final Set<String> ALLOWED_FIELD_TYPES = Set.of(
            "text", "number", "date", "boolean", "email", "select"
    );
    private static final Pattern PAGE_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]+$");

    public List<String> validate(Page page, int index) {
        List<String> errors = new ArrayList<>();
        String prefix = "pages[" + index + "]";

        if (page == null) {
            errors.add(prefix + " must not be null");
            return errors;
        }

        if (!StringUtils.hasText(page.getPageId())) {
            errors.add(prefix + ".pageId must not be empty");
        } else if (!PAGE_ID_PATTERN.matcher(page.getPageId().trim()).matches()) {
            errors.add(prefix + ".pageId must be kebab-case or snake_case (alphanumeric, '-' or '_')");
        }

        if (!StringUtils.hasText(page.getPageName())) {
            errors.add(prefix + ".pageName must not be empty");
        }

        Set<String> fieldNames = new HashSet<>();
        if (page.getFields() == null || page.getFields().isEmpty()) {
            errors.add(prefix + ".fields must contain at least 1 field");
        } else {
            for (int f = 0; f < page.getFields().size(); f++) {
                FieldDefinition field = page.getFields().get(f);
                String fPrefix = prefix + ".fields[" + f + "]";
                if (field == null) {
                    errors.add(fPrefix + " must not be null");
                    continue;
                }
                if (!StringUtils.hasText(field.getFieldName())) {
                    errors.add(fPrefix + ".fieldName must not be empty");
                } else if (!fieldNames.add(field.getFieldName())) {
                    errors.add(fPrefix + ".fieldName '" + field.getFieldName() + "' is duplicated");
                }
                if (!StringUtils.hasText(field.getLabel())) {
                    errors.add(fPrefix + ".label must not be empty");
                }
                if (!StringUtils.hasText(field.getType())
                        || !ALLOWED_FIELD_TYPES.contains(field.getType().toLowerCase())) {
                    errors.add(fPrefix + ".type must be one of " + ALLOWED_FIELD_TYPES);
                }
                if (field.getRequired() == null) {
                    errors.add(fPrefix + ".required must not be null");
                }
            }
        }

        if (page.getRecords() == null) {
            errors.add(prefix + ".records must be an array");
        } else if (!fieldNames.isEmpty()) {
            for (int r = 0; r < page.getRecords().size(); r++) {
                Map<String, Object> record = page.getRecords().get(r);
                String rPrefix = prefix + ".records[" + r + "]";
                if (record == null) {
                    errors.add(rPrefix + " must not be null");
                    continue;
                }
                for (String key : record.keySet()) {
                    if (!fieldNames.contains(key)) {
                        errors.add(rPrefix + " contains unknown field '" + key + "'");
                    }
                }
            }
        }

        return errors;
    }
}
```

### `BlueprintValidator.java`
Parses raw JSON, checks root keys (`appName`, `description`, `pages`), enforces **exactly 10 pages** with unique `pageId`s, and delegates per-page checks to `PageValidator`.

```java
package com.schema.loader.validation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.schema.loader.exception.BlueprintValidationException;
import com.schema.loader.model.Blueprint;
import com.schema.loader.model.Page;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
public class BlueprintValidator {

    public static final int REQUIRED_PAGE_COUNT = 10;

    private final ObjectMapper objectMapper;
    private final PageValidator pageValidator;

    public BlueprintValidator(ObjectMapper objectMapper, PageValidator pageValidator) {
        this.objectMapper = objectMapper;
        this.pageValidator = pageValidator;
    }

    public Blueprint parseAndValidate(String rawJson) {
        if (!StringUtils.hasText(rawJson)) {
            throw new BlueprintValidationException("Blueprint JSON must not be empty");
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(rawJson);
        } catch (JsonProcessingException ex) {
            throw new BlueprintValidationException("Invalid JSON syntax: " + ex.getOriginalMessage());
        }

        if (root == null || !root.isObject()) {
            throw new BlueprintValidationException("Blueprint root must be a JSON object");
        }

        List<String> rootErrors = new ArrayList<>();
        if (!root.has("appName") || !root.get("appName").isTextual()) {
            rootErrors.add("Missing or invalid 'appName' field");
        }
        if (!root.has("description") || !root.get("description").isTextual()) {
            rootErrors.add("Missing or invalid 'description' field");
        }
        if (!root.has("pages") || !root.get("pages").isArray()) {
            rootErrors.add("Missing or invalid 'pages' array");
        }
        if (!rootErrors.isEmpty()) {
            throw new BlueprintValidationException(rootErrors);
        }

        Blueprint blueprint;
        try {
            blueprint = objectMapper.treeToValue(root, Blueprint.class);
        } catch (JsonProcessingException ex) {
            throw new BlueprintValidationException("Failed to map JSON to Blueprint: " + ex.getOriginalMessage());
        }

        validate(blueprint);
        return blueprint;
    }

    public void validate(Blueprint blueprint) {
        if (blueprint == null) {
            throw new BlueprintValidationException("Blueprint must not be null");
        }

        List<String> errors = new ArrayList<>();
        if (!StringUtils.hasText(blueprint.getAppName())) {
            errors.add("appName must not be empty");
        }
        if (blueprint.getDescription() == null) {
            errors.add("description must not be null");
        }

        List<Page> pages = blueprint.getPages();
        if (pages == null) {
            errors.add("pages must not be null");
        } else {
            if (pages.size() != REQUIRED_PAGE_COUNT) {
                errors.add("pages must contain exactly " + REQUIRED_PAGE_COUNT + " pages, found " + pages.size());
            }

            Set<String> seenPageIds = new HashSet<>();
            for (int i = 0; i < pages.size(); i++) {
                Page page = pages.get(i);
                errors.addAll(pageValidator.validate(page, i));
                if (page != null && StringUtils.hasText(page.getPageId())) {
                    String normalizedId = page.getPageId().trim();
                    if (!seenPageIds.add(normalizedId)) {
                        errors.add("Duplicate pageId '" + normalizedId + "'");
                    }
                }
            }
        }

        if (!errors.isEmpty()) {
            throw new BlueprintValidationException(errors);
        }
    }
}
```

---

## 7. Custom LRU Cache Engine (`cache/`)

### `CacheNode.java`
Doubly linked list node storing `key`, `Page` value, `prev`, and `next`.

```java
package com.schema.loader.cache;

import com.schema.loader.model.Page;

public class CacheNode {

    final String key;
    Page value;
    CacheNode prev;
    CacheNode next;

    CacheNode(String key, Page value) {
        this.key = key;
        this.value = value;
    }

    public String getKey() {
        return key;
    }

    public Page getValue() {
        return value;
    }
}
```

### `DoublyLinkedList.java`
Hand-written doubly linked list with sentinel `head` and `tail` (`HEAD <-> MRU ... LRU <-> TAIL`).

```java
package com.schema.loader.cache;

import com.schema.loader.model.Page;

import java.util.ArrayList;
import java.util.List;

public class DoublyLinkedList {

    private final CacheNode head;
    private final CacheNode tail;
    private int size;

    public DoublyLinkedList() {
        this.head = new CacheNode(null, null);
        this.tail = new CacheNode(null, null);
        this.head.next = this.tail;
        this.tail.prev = this.head;
        this.size = 0;
    }

    public void addFirst(CacheNode node) {
        if (node == null) {
            return;
        }
        CacheNode oldFirst = head.next;
        node.prev = head;
        node.next = oldFirst;
        head.next = node;
        oldFirst.prev = node;
        size++;
    }

    public void remove(CacheNode node) {
        if (node == null || node == head || node == tail || node.prev == null || node.next == null) {
            return;
        }
        node.prev.next = node.next;
        node.next.prev = node.prev;
        node.prev = null;
        node.next = null;
        size--;
    }

    public void moveToFirst(CacheNode node) {
        if (node == null || node == head || node == tail) {
            return;
        }
        if (head.next == node) {
            return;
        }
        remove(node);
        addFirst(node);
    }

    public CacheNode removeLast() {
        if (size == 0 || tail.prev == head) {
            return null;
        }
        CacheNode lru = tail.prev;
        remove(lru);
        return lru;
    }

    public void clear() {
        CacheNode current = head.next;
        while (current != tail) {
            CacheNode next = current.next;
            current.prev = null;
            current.next = null;
            current = next;
        }
        head.next = tail;
        tail.prev = head;
        size = 0;
    }

    public List<Page> toList() {
        List<Page> pages = new ArrayList<>(size);
        CacheNode current = head.next;
        while (current != tail) {
            pages.add(current.value);
            current = current.next;
        }
        return pages;
    }

    public int size() {
        return size;
    }
}
```

### `CacheStats.java` & `LRUCache.java`
Thread-safe (`ReentrantLock`) `HashMap<String, CacheNode>` + `DoublyLinkedList` cache with O(1) `get`, `put`, `invalidate`, dynamic `resize`, and `CacheStats`.

```java
package com.schema.loader.cache;

public record CacheStats(
        int capacity,
        int currentSize,
        long hits,
        long misses,
        long totalRequests,
        double hitRatio,
        long evictions,
        String lastEvictedPage
) {
}
```

```java
package com.schema.loader.cache;

import com.schema.loader.model.Page;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;

public class LRUCache {

    public static final int DEFAULT_CAPACITY = 4;
    public static final int DEFAULT_MAX_CAPACITY = 100;

    private final Map<String, CacheNode> map;
    private final DoublyLinkedList list;
    private final ReentrantLock lock;
    private final int maxCapacity;

    private int capacity;
    private long hits;
    private long misses;
    private long evictions;
    private String lastEvictedPage;

    public LRUCache() {
        this(DEFAULT_CAPACITY, DEFAULT_MAX_CAPACITY);
    }

    public LRUCache(int initialCapacity) {
        this(initialCapacity, DEFAULT_MAX_CAPACITY);
    }

    public LRUCache(int initialCapacity, int maxCapacity) {
        if (maxCapacity < 1) {
            throw new IllegalArgumentException("maxCapacity must be >= 1");
        }
        validateCapacity(initialCapacity, maxCapacity);
        this.maxCapacity = maxCapacity;
        this.capacity = initialCapacity;
        this.map = new HashMap<>();
        this.list = new DoublyLinkedList();
        this.lock = new ReentrantLock();
    }

    public Page get(String key) {
        if (key == null) {
            return null;
        }
        lock.lock();
        try {
            CacheNode node = map.get(key);
            if (node == null) {
                misses++;
                return null;
            }
            hits++;
            list.moveToFirst(node);
            return node.value;
        } finally {
            lock.unlock();
        }
    }

    public void put(String key, Page value) {
        if (key == null || value == null) {
            return;
        }
        lock.lock();
        try {
            CacheNode existing = map.get(key);
            if (existing != null) {
                existing.value = value;
                list.moveToFirst(existing);
                return;
            }

            CacheNode node = new CacheNode(key, value);
            map.put(key, node);
            list.addFirst(node);

            while (map.size() > capacity) {
                evictLruLocked();
            }
        } finally {
            lock.unlock();
        }
    }

    public boolean invalidate(String key) {
        if (key == null) {
            return false;
        }
        lock.lock();
        try {
            CacheNode existing = map.remove(key);
            if (existing == null) {
                return false;
            }
            list.remove(existing);
            return true;
        } finally {
            lock.unlock();
        }
    }

    public CacheStats resize(int newCapacity) {
        lock.lock();
        try {
            validateCapacity(newCapacity, maxCapacity);
            this.capacity = newCapacity;
            while (map.size() > capacity) {
                evictLruLocked();
            }
            return buildStatsLocked();
        } finally {
            lock.unlock();
        }
    }

    public List<Page> getPages() {
        lock.lock();
        try {
            return list.toList();
        } finally {
            lock.unlock();
        }
    }

    public CacheStats getStats() {
        lock.lock();
        try {
            return buildStatsLocked();
        } finally {
            lock.unlock();
        }
    }

    public void clear() {
        lock.lock();
        try {
            map.clear();
            list.clear();
        } finally {
            lock.unlock();
        }
    }

    int getMapSize() {
        lock.lock();
        try {
            return map.size();
        } finally {
            lock.unlock();
        }
    }

    int getListSize() {
        lock.lock();
        try {
            return list.size();
        } finally {
            lock.unlock();
        }
    }

    private void evictLruLocked() {
        CacheNode evicted = list.removeLast();
        if (evicted != null) {
            map.remove(evicted.key);
            evictions++;
            lastEvictedPage = (evicted.value != null && evicted.value.getPageName() != null)
                    ? evicted.value.getPageName()
                    : evicted.key;
        }
    }

    private CacheStats buildStatsLocked() {
        long totalRequests = hits + misses;
        double hitRatio = 0.0;
        if (totalRequests > 0) {
            hitRatio = BigDecimal.valueOf((double) hits * 100.0 / totalRequests)
                    .setScale(2, RoundingMode.HALF_UP)
                    .doubleValue();
        }
        return new CacheStats(
                capacity,
                map.size(),
                hits,
                misses,
                totalRequests,
                hitRatio,
                evictions,
                lastEvictedPage
        );
    }

    private static void validateCapacity(int capacity, int maxCapacity) {
        if (capacity < 1 || capacity > maxCapacity) {
            throw new IllegalArgumentException(
                    "Cache capacity must be between 1 and " + maxCapacity + ", got " + capacity
            );
        }
    }
}
```

---

## 8. Service Layer (`service/`)

### `StorageService.java`
Handles atomic file persistence to `backend/data/blueprint.json` and simulates slow storage with a `1,000 ms` delay on `readBlueprintWithDelay()`.

```java
package com.schema.loader.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.schema.loader.exception.PageNotFoundException;
import com.schema.loader.exception.StorageException;
import com.schema.loader.model.Blueprint;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

@Service
public class StorageService {

    private final ObjectMapper objectMapper;
    private final Path blueprintPath;
    private final long delayMs;
    private final Object fileLock = new Object();

    public StorageService(ObjectMapper objectMapper, String blueprintPath) {
        this(objectMapper, blueprintPath, 1000L);
    }

    @Autowired
    public StorageService(
            ObjectMapper objectMapper,
            @Value("${app.storage.blueprint-path:data/blueprint.json}") String blueprintPath,
            @Value("${app.storage.delay-ms:1000}") long delayMs) {
        this.objectMapper = objectMapper;
        this.blueprintPath = Paths.get(blueprintPath);
        this.delayMs = Math.max(0L, delayMs);
    }

    public void saveBlueprint(Blueprint blueprint) {
        synchronized (fileLock) {
            try {
                Path parent = blueprintPath.toAbsolutePath().getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Path tempFile = Files.createTempFile(parent, "blueprint-", ".tmp");
                try {
                    objectMapper.writeValue(tempFile.toFile(), blueprint);
                    Files.move(tempFile, blueprintPath.toAbsolutePath(),
                            StandardCopyOption.REPLACE_EXISTING,
                            StandardCopyOption.ATOMIC_MOVE);
                } catch (IOException moveEx) {
                    Files.move(tempFile, blueprintPath.toAbsolutePath(), StandardCopyOption.REPLACE_EXISTING);
                } finally {
                    Files.deleteIfExists(tempFile);
                }
            } catch (IOException ex) {
                throw new StorageException("Failed to save blueprint to " + blueprintPath, ex);
            }
        }
    }

    public Blueprint loadBlueprintRaw() {
        synchronized (fileLock) {
            Path absolute = blueprintPath.toAbsolutePath();
            if (!Files.exists(absolute)) {
                return null;
            }
            try {
                return objectMapper.readValue(absolute.toFile(), Blueprint.class);
            } catch (IOException ex) {
                throw new StorageException("Failed to read blueprint from " + blueprintPath, ex);
            }
        }
    }

    public Blueprint loadBlueprintOrThrow() {
        Blueprint blueprint = loadBlueprintRaw();
        if (blueprint == null) {
            throw new PageNotFoundException("No blueprint has been generated yet");
        }
        return blueprint;
    }

    public Blueprint readBlueprintWithDelay() {
        applyReadDelay();
        return loadBlueprintOrThrow();
    }

    private void applyReadDelay() {
        if (delayMs <= 0) {
            return;
        }
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new StorageException("Interrupted during simulated storage read delay", ex);
        }
    }

    public Path getBlueprintPath() {
        return blueprintPath;
    }

    public long getDelayMs() {
        return delayMs;
    }
}
```

### `BlueprintService.java`
Coordinates AI generation, validation, atomic save, and cache clearing.

```java
package com.schema.loader.service;

import com.schema.loader.ai.AIProviderManager;
import com.schema.loader.cache.LRUCache;
import com.schema.loader.model.Blueprint;
import com.schema.loader.validation.BlueprintValidator;
import org.springframework.stereotype.Service;

@Service
public class BlueprintService {

    private final AIProviderManager aiProviderManager;
    private final BlueprintValidator blueprintValidator;
    private final StorageService storageService;
    private final LRUCache lruCache;

    public BlueprintService(
            AIProviderManager aiProviderManager,
            BlueprintValidator blueprintValidator,
            StorageService storageService,
            LRUCache lruCache) {
        this.aiProviderManager = aiProviderManager;
        this.blueprintValidator = blueprintValidator;
        this.storageService = storageService;
        this.lruCache = lruCache;
    }

    public Blueprint generateAndSave(String prompt) {
        String rawJson = aiProviderManager.getActiveProvider().generateBlueprint(prompt);
        Blueprint blueprint = blueprintValidator.parseAndValidate(rawJson);
        storageService.saveBlueprint(blueprint);
        lruCache.clear();
        return blueprint;
    }

    public Blueprint getBlueprint() {
        return storageService.loadBlueprintOrThrow();
    }
}
```

### `PageService.java`
Coordinates `LRUCache` + `StorageService` for page reads (cache check before delay; no lock held during delay) and persist-then-invalidate for page updates.

```java
package com.schema.loader.service;

import com.schema.loader.cache.LRUCache;
import com.schema.loader.dto.PageSummary;
import com.schema.loader.dto.UpdatePageRequest;
import com.schema.loader.exception.BlueprintValidationException;
import com.schema.loader.exception.PageNotFoundException;
import com.schema.loader.model.Blueprint;
import com.schema.loader.model.FieldDefinition;
import com.schema.loader.model.Page;
import com.schema.loader.validation.PageValidator;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class PageService {

    private final StorageService storageService;
    private final LRUCache lruCache;
    private final PageValidator pageValidator;

    public PageService(StorageService storageService, LRUCache lruCache, PageValidator pageValidator) {
        this.storageService = storageService;
        this.lruCache = lruCache;
        this.pageValidator = pageValidator;
    }

    public List<PageSummary> listPages() {
        Blueprint blueprint = storageService.loadBlueprintOrThrow();
        return blueprint.getPages().stream()
                .map(page -> new PageSummary(page.getPageId(), page.getPageName()))
                .toList();
    }

    public Page getPageById(String pageId) {
        Page cached = lruCache.get(pageId);
        if (cached != null) {
            return cached;
        }

        Blueprint blueprint = storageService.readBlueprintWithDelay();
        Page found = blueprint.getPages().stream()
                .filter(page -> page.getPageId().equals(pageId))
                .findFirst()
                .orElseThrow(() -> new PageNotFoundException("Page not found: " + pageId));

        lruCache.put(pageId, found);
        return found;
    }

    public Page updatePage(String pageId, UpdatePageRequest request) {
        Blueprint blueprint = storageService.loadBlueprintOrThrow();
        List<Page> pages = blueprint.getPages();

        int targetIndex = -1;
        for (int i = 0; i < pages.size(); i++) {
            if (pages.get(i).getPageId().equals(pageId)) {
                targetIndex = i;
                break;
            }
        }
        if (targetIndex == -1) {
            throw new PageNotFoundException("Page not found: " + pageId);
        }

        Page existing = pages.get(targetIndex);
        List<Map<String, Object>> updatedRecords = resolveUpdatedRecords(existing.getRecords(), request);

        Page updated = new Page(
                existing.getPageId(),
                request.getPageName().trim(),
                request.getFields(),
                updatedRecords
        );

        List<String> errors = pageValidator.validate(updated, targetIndex);
        if (!errors.isEmpty()) {
            throw new BlueprintValidationException(errors);
        }

        List<Page> updatedPages = new ArrayList<>(pages);
        updatedPages.set(targetIndex, updated);
        blueprint.setPages(updatedPages);

        // Persist first; if this throws StorageException, cache remains untouched.
        storageService.saveBlueprint(blueprint);
        lruCache.invalidate(pageId);

        return updated;
    }

    private List<Map<String, Object>> resolveUpdatedRecords(
            List<Map<String, Object>> existingRecords,
            UpdatePageRequest request) {
        if (request.getRecords() != null) {
            return request.getRecords();
        }
        if (existingRecords == null) {
            return List.of();
        }
        Set<String> allowedFieldNames = request.getFields().stream()
                .map(FieldDefinition::getFieldName)
                .collect(Collectors.toSet());

        List<Map<String, Object>> pruned = new ArrayList<>(existingRecords.size());
        for (Map<String, Object> record : existingRecords) {
            Map<String, Object> filtered = new HashMap<>();
            if (record != null) {
                record.forEach((k, v) -> {
                    if (allowedFieldNames.contains(k)) {
                        filtered.put(k, v);
                    }
                });
            }
            pruned.add(filtered);
        }
        return pruned;
    }
}
```

### `CacheService.java`
Exposes cache statistics, MRU → LRU ordered pages (`MRU` / `MID` / `LRU`), and runtime capacity resizing.

```java
package com.schema.loader.service;

import com.schema.loader.cache.LRUCache;
import com.schema.loader.dto.CachePagesResponse;
import com.schema.loader.dto.CachePagesResponse.CachePageEntry;
import com.schema.loader.dto.CacheStatsResponse;
import com.schema.loader.model.Page;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class CacheService {

    private final LRUCache lruCache;

    public CacheService(LRUCache lruCache) {
        this.lruCache = lruCache;
    }

    public CacheStatsResponse getStats() {
        return CacheStatsResponse.from(lruCache.getStats());
    }

    public CachePagesResponse getCachedPages() {
        List<Page> ordered = lruCache.getPages();
        int n = ordered.size();
        List<CachePageEntry> entries = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            Page page = ordered.get(i);
            String position;
            if (i == 0) {
                position = "MRU";
            } else if (i == n - 1) {
                position = "LRU";
            } else {
                position = "MID";
            }
            entries.add(new CachePageEntry(page.getPageId(), page.getPageName(), position));
        }
        return new CachePagesResponse(entries);
    }

    public CacheStatsResponse resizeCapacity(int capacity) {
        return CacheStatsResponse.from(lruCache.resize(capacity));
    }
}
```

---

## 9. REST Controllers (`controller/`)

### `BlueprintController.java`
```java
package com.schema.loader.controller;

import com.schema.loader.dto.GenerateBlueprintRequest;
import com.schema.loader.model.Blueprint;
import com.schema.loader.service.BlueprintService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/blueprints")
public class BlueprintController {

    private final BlueprintService blueprintService;

    public BlueprintController(BlueprintService blueprintService) {
        this.blueprintService = blueprintService;
    }

    @PostMapping("/generate")
    public ResponseEntity<Blueprint> generateBlueprint(@Valid @RequestBody GenerateBlueprintRequest request) {
        Blueprint blueprint = blueprintService.generateAndSave(request.getPrompt());
        return ResponseEntity.ok(blueprint);
    }

    @GetMapping
    public ResponseEntity<Blueprint> getBlueprint() {
        return ResponseEntity.ok(blueprintService.getBlueprint());
    }
}
```

### `PageController.java`
```java
package com.schema.loader.controller;

import com.schema.loader.dto.PageSummary;
import com.schema.loader.dto.UpdatePageRequest;
import com.schema.loader.model.Page;
import com.schema.loader.service.PageService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/pages")
public class PageController {

    private final PageService pageService;

    public PageController(PageService pageService) {
        this.pageService = pageService;
    }

    @GetMapping
    public ResponseEntity<List<PageSummary>> listPages() {
        return ResponseEntity.ok(pageService.listPages());
    }

    @GetMapping("/{id}")
    public ResponseEntity<Page> getPageById(@PathVariable("id") String id) {
        return ResponseEntity.ok(pageService.getPageById(id));
    }

    @PutMapping("/{id}")
    public ResponseEntity<Page> updatePage(
            @PathVariable("id") String id,
            @Valid @RequestBody UpdatePageRequest request) {
        return ResponseEntity.ok(pageService.updatePage(id, request));
    }
}
```

### `CacheController.java`
```java
package com.schema.loader.controller;

import com.schema.loader.dto.CacheCapacityRequest;
import com.schema.loader.dto.CachePagesResponse;
import com.schema.loader.dto.CacheStatsResponse;
import com.schema.loader.service.CacheService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/cache")
public class CacheController {

    private final CacheService cacheService;

    public CacheController(CacheService cacheService) {
        this.cacheService = cacheService;
    }

    @GetMapping("/stats")
    public ResponseEntity<CacheStatsResponse> getStats() {
        return ResponseEntity.ok(cacheService.getStats());
    }

    @GetMapping("/pages")
    public ResponseEntity<CachePagesResponse> getCachedPages() {
        return ResponseEntity.ok(cacheService.getCachedPages());
    }

    @PutMapping("/capacity")
    public ResponseEntity<CacheStatsResponse> updateCapacity(@Valid @RequestBody CacheCapacityRequest request) {
        return ResponseEntity.ok(cacheService.resizeCapacity(request.getCapacity()));
    }
}
```

---

## 10. Frontend (`frontend/`)

### `frontend/package.json` & `frontend/vite.config.js`
Configures React 19, Vite 8, Tailwind CSS 4, and the `/api` dev proxy to `http://localhost:8080`.

```json
{
  "name": "ai-app-schema-loader-frontend",
  "private": true,
  "version": "0.1.0",
  "type": "module",
  "scripts": {
    "dev": "vite",
    "build": "vite build",
    "preview": "vite preview"
  },
  "dependencies": {
    "react": "^19.3.1",
    "react-dom": "^19.3.1"
  },
  "devDependencies": {
    "@tailwindcss/vite": "^4.3.5",
    "@vitejs/plugin-react": "^5.0.0",
    "tailwindcss": "^4.3.5",
    "vite": "^8.4.1"
  }
}
```

```javascript
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import tailwindcss from '@tailwindcss/vite';

export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
});
```

### `frontend/src/main.jsx`, `App.jsx`, & `index.css`
```jsx
import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import App from './App.jsx';
import './index.css';

createRoot(document.getElementById('root')).render(
  <StrictMode>
    <App />
  </StrictMode>
);
```

```jsx
import Dashboard from './pages/Dashboard.jsx';

export default function App() {
  return <Dashboard />;
}
```

```css
@import "tailwindcss";
```

---

### Services & Utilities (`frontend/src/services/` & `utils/`)

#### `api.js`
Shared `fetch` wrapper that parses JSON and throws structured errors with HTTP `status`.

```javascript
const API_BASE_URL = (import.meta.env.VITE_API_BASE_URL || '').replace(/\/$/, '');

export async function apiRequest(path, options = {}) {
  const url = `${API_BASE_URL}${path}`;
  const response = await fetch(url, {
    headers: {
      'Content-Type': 'application/json',
      ...(options.headers || {}),
    },
    ...options,
  });

  const text = await response.text();
  let data = null;
  if (text) {
    try {
      data = JSON.parse(text);
    } catch {
      data = { message: text };
    }
  }

  if (!response.ok) {
    const error = new Error(data?.message || `Request failed with status ${response.status}`);
    error.status = response.status;
    error.data = data;
    throw error;
  }

  return data;
}
```

#### `blueprintService.js`, `pageService.js`, `cacheService.js`, & `formatters.js`
```javascript
// blueprintService.js
import { apiRequest } from './api.js';

export function generateBlueprint(prompt) {
  return apiRequest('/api/blueprints/generate', {
    method: 'POST',
    body: JSON.stringify({ prompt }),
  });
}

export function getBlueprint() {
  return apiRequest('/api/blueprints');
}
```

```javascript
// pageService.js
import { apiRequest } from './api.js';

export function getPages() {
  return apiRequest('/api/pages');
}

export function getPageById(pageId) {
  return apiRequest(`/api/pages/${encodeURIComponent(pageId)}`);
}

export function updatePage(pageId, payload) {
  return apiRequest(`/api/pages/${encodeURIComponent(pageId)}`, {
    method: 'PUT',
    body: JSON.stringify(payload),
  });
}
```

```javascript
// cacheService.js
import { apiRequest } from './api.js';

export function getCacheStats() {
  return apiRequest('/api/cache/stats');
}

export function getCachePages() {
  return apiRequest('/api/cache/pages');
}
```

```javascript
// formatters.js
export function formatDurationMs(ms) {
  if (ms === null || ms === undefined || Number.isNaN(ms)) {
    return '—';
  }
  return `${Math.round(ms)} ms`;
}

export function formatCellValue(value) {
  if (value === null || value === undefined) {
    return '—';
  }
  if (typeof value === 'boolean') {
    return value ? 'Yes' : 'No';
  }
  return String(value);
}
```

---

### React Hooks (`frontend/src/hooks/`)

#### `useBlueprint.js`
Loads any existing saved blueprint on mount and exposes `generate(prompt)`.

```javascript
import { useCallback, useEffect, useState } from 'react';
import { generateBlueprint, getBlueprint } from '../services/blueprintService.js';

export function useBlueprint() {
  const [blueprint, setBlueprint] = useState(null);
  const [generating, setGenerating] = useState(false);
  const [error, setError] = useState('');

  const loadExistingBlueprint = useCallback(async () => {
    try {
      const existing = await getBlueprint();
      setBlueprint(existing);
    } catch (err) {
      if (err.status !== 404) {
        setError(err.message || 'Failed to load blueprint');
      }
    }
  }, []);

  useEffect(() => {
    loadExistingBlueprint();
  }, [loadExistingBlueprint]);

  const generate = useCallback(async (prompt) => {
    setGenerating(true);
    setError('');
    try {
      const created = await generateBlueprint(prompt);
      setBlueprint(created);
      return created;
    } catch (err) {
      setError(err.message || 'Failed to generate blueprint');
      return null;
    } finally {
      setGenerating(false);
    }
  }, []);

  return {
    blueprint,
    generating,
    error,
    clearError: () => setError(''),
    generate,
    reloadBlueprint: loadExistingBlueprint,
  };
}
```

#### `usePages.js`
Fetches the 10-page list, fetches individual pages while measuring elapsed response time in `ms`, and handles 404/network errors.

```javascript
import { useCallback, useState } from 'react';
import { getPageById, getPages } from '../services/pageService.js';

export function usePages() {
  const [pages, setPages] = useState([]);
  const [selectedPageId, setSelectedPageId] = useState(null);
  const [selectedPage, setSelectedPage] = useState(null);
  const [loadingPage, setLoadingPage] = useState(false);
  const [pageError, setPageError] = useState('');
  const [lastElapsedMs, setLastElapsedMs] = useState(null);

  const loadPages = useCallback(async () => {
    try {
      const list = await getPages();
      setPages(list || []);
      return list || [];
    } catch (err) {
      if (err.status === 404) {
        setPages([]);
        return [];
      }
      setPageError(err.message || 'Failed to load page list');
      return [];
    }
  }, []);

  const selectPage = useCallback(async (pageId) => {
    setSelectedPageId(pageId);
    setLoadingPage(true);
    setPageError('');
    const start = performance.now();
    try {
      const page = await getPageById(pageId);
      setLastElapsedMs(performance.now() - start);
      setSelectedPage(page);
      return page;
    } catch (err) {
      setLastElapsedMs(performance.now() - start);
      setSelectedPage(null);
      if (err.status === 404) {
        setPageError(`Page "${pageId}" was not found (404).`);
      } else {
        setPageError(err.message || 'Network error while fetching page.');
      }
      return null;
    } finally {
      setLoadingPage(false);
    }
  }, []);

  const resetSelection = useCallback(() => {
    setSelectedPageId(null);
    setSelectedPage(null);
    setPageError('');
    setLastElapsedMs(null);
  }, []);

  return {
    pages,
    setPages,
    selectedPageId,
    selectedPage,
    loadingPage,
    pageError,
    lastElapsedMs,
    loadPages,
    selectPage,
    resetSelection,
  };
}
```

#### `useCacheStats.js`
Fetches cache stats and MRU → LRU page list on mount and whenever `refreshCache()` is called.

```javascript
import { useCallback, useEffect, useState } from 'react';
import { getCachePages, getCacheStats } from '../services/cacheService.js';

export function useCacheStats() {
  const [stats, setStats] = useState(null);
  const [cachedPages, setCachedPages] = useState([]);
  const [cacheError, setCacheError] = useState('');

  const refreshCache = useCallback(async () => {
    try {
      const [statsRes, pagesRes] = await Promise.all([getCacheStats(), getCachePages()]);
      setStats(statsRes);
      setCachedPages(pagesRes?.pages || []);
      setCacheError('');
    } catch (err) {
      setCacheError(err.message || 'Failed to load cache state');
    }
  }, []);

  useEffect(() => {
    refreshCache();
  }, [refreshCache]);

  return {
    stats,
    cachedPages,
    cacheError,
    refreshCache,
  };
}
```

---

### Pages & Components (`frontend/src/pages/` & `components/`)

#### `Dashboard.jsx`
Top-level 3-column dashboard coordinating `PromptInput`, `PageSidebar`, `PageViewer`/`PageEditor`, and `CacheInspector`.

```jsx
import { useEffect, useState } from 'react';
import PromptInput from '../components/PromptInput.jsx';
import PageSidebar from '../components/PageSidebar.jsx';
import PageViewer from '../components/PageViewer.jsx';
import PageEditor from '../components/PageEditor.jsx';
import CacheInspector from '../components/CacheInspector.jsx';
import { useBlueprint } from '../hooks/useBlueprint.js';
import { usePages } from '../hooks/usePages.js';
import { useCacheStats } from '../hooks/useCacheStats.js';
import { updatePage } from '../services/pageService.js';

export default function Dashboard() {
  const { blueprint, generating, error, clearError, generate } = useBlueprint();
  const {
    pages,
    selectedPageId,
    selectedPage,
    loadingPage,
    pageError,
    lastElapsedMs,
    loadPages,
    selectPage,
    resetSelection,
  } = usePages();
  const {
    stats,
    cachedPages,
    cacheError,
    refreshCache,
  } = useCacheStats();

  const [editing, setEditing] = useState(false);
  const [savingPage, setSavingPage] = useState(false);
  const [saveError, setSaveError] = useState('');
  const [saveMessage, setSaveMessage] = useState('');

  useEffect(() => {
    loadPages();
  }, [loadPages]);

  const handleGenerate = async (prompt) => {
    const created = await generate(prompt);
    if (created) {
      setEditing(false);
      setSaveMessage('');
      resetSelection();
      await Promise.all([loadPages(), refreshCache()]);
    }
  };

  const handleSelectPage = async (pageId) => {
    setEditing(false);
    setSaveError('');
    setSaveMessage('');
    await selectPage(pageId);
    await refreshCache();
  };

  const handleSavePage = async (pageId, payload) => {
    setSavingPage(true);
    setSaveError('');
    setSaveMessage('');
    try {
      await updatePage(pageId, payload);
      setEditing(false);
      await loadPages();
      await selectPage(pageId);
      await refreshCache();
      setSaveMessage('Page updated, persisted to JSON, and cache entry invalidated.');
    } catch (err) {
      setSaveError(err.message || 'Failed to save page changes');
    } finally {
      setSavingPage(false);
    }
  };

  return (
    <div className="mx-auto max-w-7xl space-y-6 p-6">
      <PromptInput
        onGenerate={handleGenerate}
        loading={generating}
        error={error}
        onClearError={clearError}
      />

      {blueprint && (
        <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-200 bg-white px-5 py-3 shadow-sm">
          <div>
            <span className="text-sm font-semibold text-slate-900">{blueprint.appName}</span>
            <span className="mx-2 text-slate-300">|</span>
            <span className="text-sm text-slate-600">{blueprint.description}</span>
          </div>
          <span className="rounded-full bg-indigo-50 px-3 py-1 text-xs font-medium text-indigo-700">
            {pages.length} pages loaded
          </span>
        </div>
      )}

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
        <div className="lg:col-span-3">
          <PageSidebar
            pages={pages}
            selectedPageId={selectedPageId}
            onSelectPage={handleSelectPage}
            disabled={loadingPage || savingPage}
          />
        </div>
        <div className="lg:col-span-6">
          {editing && selectedPage ? (
            <PageEditor
              key={selectedPage.pageId}
              page={selectedPage}
              onSave={handleSavePage}
              onCancel={() => {
                setEditing(false);
                setSaveError('');
              }}
              saving={savingPage}
              error={saveError}
            />
          ) : (
            <PageViewer
              page={selectedPage}
              loading={loadingPage}
              error={pageError}
              elapsedMs={lastElapsedMs}
              onEdit={selectedPage ? () => setEditing(true) : null}
              saveMessage={saveMessage}
            />
          )}
        </div>
        <div className="lg:col-span-3">
          <CacheInspector
            stats={stats}
            cachedPages={cachedPages}
            error={cacheError}
          />
        </div>
      </div>
    </div>
  );
}
```

#### `PromptInput.jsx`
```jsx
import { useState } from 'react';
import LoadingSpinner from './LoadingSpinner.jsx';
import ErrorMessage from './ErrorMessage.jsx';

const EXAMPLE_PROMPT =
  'Generate a 10-page Hospital Management System. Include Patients, Doctors, Appointments, Billing, Departments, Staff, Pharmacy, Lab Reports, Admissions, and Dashboard. Give each page field definitions and realistic sample records. Return JSON matching the required schema.';

export default function PromptInput({ onGenerate, loading, error, onClearError }) {
  const [prompt, setPrompt] = useState(EXAMPLE_PROMPT);

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!prompt.trim() || loading) {
      return;
    }
    await onGenerate(prompt.trim());
  };

  return (
    <section className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
      <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
        <div>
          <h1 className="text-lg font-semibold text-slate-900">
            AI App Schema Loader with Smart Caching Engine
          </h1>
          <p className="text-sm text-slate-500">
            Describe an application in plain English to generate a validated 10-page JSON blueprint.
          </p>
        </div>
      </div>

      <form onSubmit={handleSubmit} className="space-y-3">
        <textarea
          rows={3}
          value={prompt}
          onChange={(e) => setPrompt(e.target.value)}
          placeholder="Describe the 10-page application you want to generate..."
          className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900 focus:border-indigo-500 focus:outline-none focus:ring-2 focus:ring-indigo-200"
          disabled={loading}
        />

        <div className="flex flex-wrap items-center gap-3">
          <button
            type="submit"
            disabled={loading || !prompt.trim()}
            className="inline-flex items-center rounded-lg bg-indigo-600 px-4 py-2 text-sm font-medium text-white transition hover:bg-indigo-700 disabled:cursor-not-allowed disabled:bg-indigo-300"
          >
            {loading ? 'Generating...' : 'Generate Blueprint'}
          </button>

          {loading && <LoadingSpinner label="Calling Gemini and validating 10-page blueprint..." />}
        </div>
      </form>

      {error && (
        <div className="mt-3">
          <ErrorMessage message={error} onDismiss={onClearError} />
        </div>
      )}
    </section>
  );
}
```

#### `PageSidebar.jsx`
```jsx
export default function PageSidebar({ pages, selectedPageId, onSelectPage, disabled }) {
  return (
    <aside className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
      <div className="mb-3 flex items-center justify-between">
        <h2 className="text-sm font-semibold uppercase tracking-wide text-slate-600">
          Pages
        </h2>
        <span className="rounded-full bg-slate-100 px-2 py-0.5 text-xs font-medium text-slate-600">
          {pages.length}
        </span>
      </div>

      {pages.length === 0 ? (
        <p className="text-sm text-slate-500">
          Generate a blueprint to list its 10 pages.
        </p>
      ) : (
        <nav aria-label="Application pages" className="space-y-1">
          {pages.map((page, index) => {
            const active = page.pageId === selectedPageId;
            return (
              <button
                key={page.pageId}
                type="button"
                disabled={disabled}
                onClick={() => onSelectPage(page.pageId)}
                className={`flex w-full items-center justify-between rounded-lg px-3 py-2 text-left text-sm transition ${
                  active
                    ? 'bg-indigo-600 font-medium text-white shadow-sm'
                    : 'text-slate-700 hover:bg-slate-100'
                } disabled:cursor-wait`}
              >
                <span className="truncate">
                  {index + 1}. {page.pageName}
                </span>
                <span
                  className={`ml-2 text-xs ${
                    active ? 'text-indigo-100' : 'text-slate-400'
                  }`}
                >
                  {page.pageId}
                </span>
              </button>
            );
          })}
        </nav>
      )}
    </aside>
  );
}
```

#### `PageViewer.jsx`
```jsx
import LoadingSpinner from './LoadingSpinner.jsx';
import ErrorMessage from './ErrorMessage.jsx';
import { formatCellValue, formatDurationMs } from '../utils/formatters.js';

export default function PageViewer({
  page,
  loading,
  error,
  elapsedMs,
  onEdit,
  saveMessage,
}) {
  if (loading) {
    return (
      <section className="flex min-h-[320px] items-center justify-center rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
        <LoadingSpinner label="Loading page from backend..." />
      </section>
    );
  }

  if (error) {
    return (
      <section className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
        <ErrorMessage message={error} />
      </section>
    );
  }

  if (!page) {
    return (
      <section className="flex min-h-[320px] items-center justify-center rounded-xl border border-dashed border-slate-300 bg-white p-6 text-center shadow-sm">
        <div>
          <h2 className="text-base font-medium text-slate-700">No Page Selected</h2>
          <p className="mt-1 text-sm text-slate-500">
            Select any page from the left sidebar to inspect its fields and sample records.
          </p>
        </div>
      </section>
    );
  }

  const fields = page.fields || [];
  const records = page.records || [];

  return (
    <section className="space-y-6 rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-100 pb-4">
        <div>
          <h2 className="text-xl font-semibold text-slate-900">{page.pageName}</h2>
          <p className="text-xs text-slate-500">Page ID: {page.pageId}</p>
        </div>

        <div className="flex items-center gap-2">
          <span
            className={`rounded-full px-3 py-1 text-xs font-semibold ${
              elapsedMs !== null && elapsedMs < 200
                ? 'bg-emerald-100 text-emerald-800'
                : 'bg-amber-100 text-amber-800'
            }`}
          >
            Response: {formatDurationMs(elapsedMs)}
          </span>
          {onEdit && (
            <button
              type="button"
              onClick={onEdit}
              className="rounded-lg border border-indigo-200 bg-indigo-50 px-3 py-1 text-xs font-semibold text-indigo-700 transition hover:bg-indigo-100"
            >
              Edit Page
            </button>
          )}
        </div>
      </div>

      {saveMessage && (
        <div className="rounded-lg border border-emerald-200 bg-emerald-50 px-4 py-2.5 text-sm text-emerald-800">
          {saveMessage}
        </div>
      )}

      <div>
        <h3 className="mb-2 text-sm font-semibold uppercase tracking-wide text-slate-600">
          Field Definitions ({fields.length})
        </h3>
        <div className="overflow-x-auto rounded-lg border border-slate-200">
          <table className="min-w-full divide-y divide-slate-200 text-left text-sm">
            <thead className="bg-slate-50 text-xs uppercase text-slate-500">
              <tr>
                <th className="px-4 py-2.5">Field Name</th>
                <th className="px-4 py-2.5">Label</th>
                <th className="px-4 py-2.5">Type</th>
                <th className="px-4 py-2.5">Required</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100 bg-white">
              {fields.map((field) => (
                <tr key={field.fieldName}>
                  <td className="px-4 py-2 font-mono text-xs text-slate-800">{field.fieldName}</td>
                  <td className="px-4 py-2 text-slate-700">{field.label}</td>
                  <td className="px-4 py-2">
                    <span className="rounded bg-slate-100 px-2 py-0.5 text-xs text-slate-700">
                      {field.type}
                    </span>
                  </td>
                  <td className="px-4 py-2 text-slate-700">{field.required ? 'Yes' : 'No'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      <div>
        <h3 className="mb-2 text-sm font-semibold uppercase tracking-wide text-slate-600">
          Sample Records ({records.length})
        </h3>
        {records.length === 0 ? (
          <p className="text-sm text-slate-500">No sample records on this page.</p>
        ) : (
          <div className="overflow-x-auto rounded-lg border border-slate-200">
            <table className="min-w-full divide-y divide-slate-200 text-left text-sm">
              <thead className="bg-slate-50 text-xs uppercase text-slate-500">
                <tr>
                  {fields.map((field) => (
                    <th key={field.fieldName} className="px-4 py-2.5">
                      {field.label || field.fieldName}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100 bg-white">
                {records.map((record, idx) => (
                  <tr key={idx}>
                    {fields.map((field) => (
                      <td key={field.fieldName} className="px-4 py-2 text-slate-700">
                        {formatCellValue(record?.[field.fieldName])}
                      </td>
                    ))}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </section>
  );
}
```

#### `PageEditor.jsx`
```jsx
import { useState } from 'react';
import ErrorMessage from './ErrorMessage.jsx';

const FIELD_TYPES = ['text', 'number', 'date', 'boolean', 'email', 'select'];

export default function PageEditor({ page, onSave, onCancel, saving, error }) {
  const [pageName, setPageName] = useState(page.pageName || '');
  const [fields, setFields] = useState(
    (page.fields || []).map((f) => ({
      fieldName: f.fieldName || '',
      label: f.label || '',
      type: f.type || 'text',
      required: Boolean(f.required),
    }))
  );

  const handleFieldChange = (index, key, value) => {
    setFields((prev) =>
      prev.map((field, idx) => (idx === index ? { ...field, [key]: value } : field))
    );
  };

  const handleAddField = () => {
    setFields((prev) => [
      ...prev,
      { fieldName: '', label: '', type: 'text', required: false },
    ]);
  };

  const handleRemoveField = (index) => {
    if (fields.length <= 1) {
      return;
    }
    setFields((prev) => prev.filter((_, idx) => idx !== index));
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    await onSave(page.pageId, {
      pageName: pageName.trim(),
      fields: fields.map((f) => ({
        fieldName: f.fieldName.trim(),
        label: f.label.trim(),
        type: f.type,
        required: Boolean(f.required),
      })),
    });
  };

  return (
    <section className="space-y-5 rounded-xl border border-indigo-200 bg-white p-6 shadow-sm">
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-100 pb-4">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">Edit Page: {page.pageName}</h2>
          <p className="text-xs text-slate-500">Page ID: {page.pageId}</p>
        </div>
        <button
          type="button"
          onClick={onCancel}
          disabled={saving}
          className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50"
        >
          Cancel
        </button>
      </div>

      {error && <ErrorMessage message={error} />}

      <form onSubmit={handleSubmit} className="space-y-4">
        <div>
          <label className="mb-1 block text-xs font-semibold uppercase tracking-wide text-slate-600">
            Page Title
          </label>
          <input
            type="text"
            value={pageName}
            onChange={(e) => setPageName(e.target.value)}
            disabled={saving}
            required
            className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm text-slate-900 focus:border-indigo-500 focus:outline-none focus:ring-2 focus:ring-indigo-200"
          />
        </div>

        <div className="space-y-2">
          <div className="flex items-center justify-between">
            <label className="text-xs font-semibold uppercase tracking-wide text-slate-600">
              Field Definitions ({fields.length})
            </label>
            <button
              type="button"
              onClick={handleAddField}
              disabled={saving}
              className="rounded-lg bg-slate-100 px-2.5 py-1 text-xs font-medium text-slate-700 hover:bg-slate-200"
            >
              + Add Field
            </button>
          </div>

          <div className="space-y-2">
            {fields.map((field, index) => (
              <div
                key={index}
                className="grid grid-cols-1 gap-2 rounded-lg border border-slate-200 bg-slate-50 p-3 sm:grid-cols-12 sm:items-center"
              >
                <input
                  type="text"
                  placeholder="fieldName"
                  value={field.fieldName}
                  onChange={(e) => handleFieldChange(index, 'fieldName', e.target.value)}
                  disabled={saving}
                  required
                  className="rounded border border-slate-300 bg-white px-2.5 py-1.5 font-mono text-xs sm:col-span-3"
                />
                <input
                  type="text"
                  placeholder="Label"
                  value={field.label}
                  onChange={(e) => handleFieldChange(index, 'label', e.target.value)}
                  disabled={saving}
                  required
                  className="rounded border border-slate-300 bg-white px-2.5 py-1.5 text-xs sm:col-span-3"
                />
                <select
                  value={field.type}
                  onChange={(e) => handleFieldChange(index, 'type', e.target.value)}
                  disabled={saving}
                  className="rounded border border-slate-300 bg-white px-2 py-1.5 text-xs sm:col-span-3"
                >
                  {FIELD_TYPES.map((t) => (
                    <option key={t} value={t}>
                      {t}
                    </option>
                  ))}
                </select>
                <label className="flex items-center gap-1.5 text-xs text-slate-700 sm:col-span-2">
                  <input
                    type="checkbox"
                    checked={field.required}
                    onChange={(e) => handleFieldChange(index, 'required', e.target.checked)}
                    disabled={saving}
                  />
                  Required
                </label>
                <button
                  type="button"
                  onClick={() => handleRemoveField(index)}
                  disabled={saving || fields.length <= 1}
                  className="text-xs font-medium text-rose-600 hover:text-rose-800 disabled:text-slate-300 sm:col-span-1"
                >
                  Remove
                </button>
              </div>
            ))}
          </div>
        </div>

        <div className="flex items-center gap-3 pt-2">
          <button
            type="submit"
            disabled={saving}
            className="rounded-lg bg-indigo-600 px-4 py-2 text-sm font-medium text-white transition hover:bg-indigo-700 disabled:bg-indigo-300"
          >
            {saving ? 'Saving...' : 'Save Changes'}
          </button>
          <button
            type="button"
            onClick={onCancel}
            disabled={saving}
            className="rounded-lg border border-slate-300 px-4 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50"
          >
            Cancel
          </button>
        </div>
      </form>
    </section>
  );
}
```

#### `CacheInspector.jsx`, `CacheStatsCards.jsx`, & `CachePageList.jsx`
```jsx
// CacheInspector.jsx
import CacheStatsCards from './CacheStatsCards.jsx';
import CachePageList from './CachePageList.jsx';
import ErrorMessage from './ErrorMessage.jsx';

export default function CacheInspector({ stats, cachedPages, error }) {
  return (
    <aside className="space-y-4 rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
      <div className="flex items-center justify-between">
        <h2 className="text-sm font-semibold uppercase tracking-wide text-slate-600">
          Cache Inspector
        </h2>
        <span className="rounded-full bg-slate-100 px-2 py-0.5 text-[11px] font-medium text-slate-600">
          LRU
        </span>
      </div>

      {error && <ErrorMessage message={error} />}

      <CacheStatsCards stats={stats} />
      <CachePageList pages={cachedPages} />
    </aside>
  );
}
```

```jsx
// CacheStatsCards.jsx
export default function CacheStatsCards({ stats }) {
  if (!stats) {
    return null;
  }

  const cards = [
    { label: 'Hits', value: stats.hits, tone: 'text-emerald-700 bg-emerald-50 border-emerald-200' },
    { label: 'Misses', value: stats.misses, tone: 'text-amber-700 bg-amber-50 border-amber-200' },
    { label: 'Hit Ratio', value: `${stats.hitRatio}%`, tone: 'text-indigo-700 bg-indigo-50 border-indigo-200' },
    { label: 'Evictions', value: stats.evictions, tone: 'text-rose-700 bg-rose-50 border-rose-200' },
  ];

  return (
    <div className="space-y-2.5">
      <div className="grid grid-cols-2 gap-2">
        {cards.map((card) => (
          <div key={card.label} className={`rounded-lg border px-3 py-2 ${card.tone}`}>
            <div className="text-xs font-medium opacity-80">{card.label}</div>
            <div className="mt-0.5 text-lg font-bold">{card.value}</div>
          </div>
        ))}
      </div>

      <div className="rounded-lg border border-slate-200 bg-slate-50 px-3 py-2 text-xs text-slate-600 space-y-1">
        <div className="flex justify-between">
          <span>Size / Capacity</span>
          <span className="font-semibold text-slate-900">
            {stats.currentSize} / {stats.capacity}
          </span>
        </div>
        <div className="flex justify-between">
          <span>Total Requests</span>
          <span className="font-semibold text-slate-900">{stats.totalRequests}</span>
        </div>
        <div className="flex justify-between">
          <span>Last Evicted</span>
          <span className="font-semibold text-slate-900 truncate max-w-[140px]">
            {stats.lastEvictedPage || 'None'}
          </span>
        </div>
      </div>
    </div>
  );
}
```

```jsx
// CachePageList.jsx
export default function CachePageList({ pages }) {
  return (
    <div>
      <h3 className="mb-2 text-xs font-semibold uppercase tracking-wide text-slate-500">
        Cached Pages (MRU → LRU)
      </h3>

      {!pages || pages.length === 0 ? (
        <p className="rounded-lg border border-dashed border-slate-200 px-3 py-3 text-xs text-slate-500">
          Cache is currently empty.
        </p>
      ) : (
        <ul className="space-y-1.5">
          {pages.map((entry) => {
            const badgeClass =
              entry.position === 'MRU'
                ? 'bg-emerald-100 text-emerald-800'
                : entry.position === 'LRU'
                  ? 'bg-rose-100 text-rose-800'
                  : 'bg-slate-100 text-slate-700';

            return (
              <li
                key={entry.pageId}
                className="flex items-center justify-between rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs"
              >
                <div className="min-w-0">
                  <div className="truncate font-medium text-slate-900">{entry.pageName}</div>
                  <div className="truncate font-mono text-[11px] text-slate-400">
                    {entry.pageId}
                  </div>
                </div>
                <span className={`ml-2 shrink-0 rounded px-2 py-0.5 font-semibold ${badgeClass}`}>
                  {entry.position}
                </span>
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}
```

#### `LoadingSpinner.jsx` & `ErrorMessage.jsx`
```jsx
// LoadingSpinner.jsx
export default function LoadingSpinner({ label = 'Loading...' }) {
  return (
    <div className="inline-flex items-center gap-2 text-sm text-slate-600" role="status">
      <span className="h-4 w-4 animate-spin rounded-full border-2 border-indigo-600 border-t-transparent" />
      <span>{label}</span>
    </div>
  );
}
```

```jsx
// ErrorMessage.jsx
export default function ErrorMessage({ message, onDismiss }) {
  if (!message) {
    return null;
  }

  return (
    <div
      className="flex items-start justify-between gap-3 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800"
      role="alert"
    >
      <div>
        <span className="font-semibold">Error: </span>
        <span>{message}</span>
      </div>
      {onDismiss && (
        <button
          type="button"
          onClick={onDismiss}
          className="text-xs font-medium text-red-700 hover:text-red-900"
        >
          Dismiss
        </button>
      )}
    </div>
  );
}
```

---

## 11. Backend Test Suite (`backend/src/test/java/com/schema/loader/`)

- **`ai/BlueprintValidatorTest.java`** (11 tests): Validates JSON syntax, required root keys, exact 10-page requirement, unique `pageId`, non-empty `pageName`, field definitions, record key consistency, and non-overwrite on invalid AI output.
- **`ai/GeminiProviderTest.java`** (5 tests): Mocked `Client`/`Models` testing missing key (`503`), markdown fence stripping, empty response (`502`), bounded transient retry (`503`), and non-retryable auth errors (`401`).
- **`cache/DoublyLinkedListTest.java`** (5 tests): Tests sentinel ordering, `addFirst`, `moveToFirst`, `remove`, `removeLast`, and `clear`.
- **`cache/LRUCacheTest.java`** (11 tests): Tests zero-request stats, hit/miss ordering, duplicate key updates, LRU eviction, capacity `1`, invalidation without eviction count, `resize` down/up, invalid capacity rejection, 2-decimal `hitRatio`, and 12-thread concurrent consistency.
- **`service/PageServiceTest.java`** (5 tests): Tests hit skipping storage, miss reading once, 404 not cached, persist-then-invalidate without eviction count, failed write keeping cache intact, and editing uncached pages.
- **`service/StorageServiceTest.java`** (3 tests): Tests missing file handling, `PageNotFoundException`, and simulated read delay.
