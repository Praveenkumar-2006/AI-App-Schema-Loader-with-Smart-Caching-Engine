package com.schema.loader.service;

import com.schema.loader.cache.CachedPage;
import com.schema.loader.cache.LRUCache;
import com.schema.loader.dto.PageSchemaResponse;
import com.schema.loader.dto.PageSchemaSummaryResponse;
import com.schema.loader.dto.PageSchemaVersionResponse;
import com.schema.loader.dto.PageSchemaVersionSummaryResponse;
import com.schema.loader.dto.RestorePageVersionRequest;
import com.schema.loader.dto.RestorePageVersionResponse;
import com.schema.loader.dto.UpdatePageSchemaRequest;
import com.schema.loader.exception.ResourceNotFoundException;
import com.schema.loader.exception.StorageException;
import com.schema.loader.persistence.entity.PageSchemaVersionEntity;
import com.schema.loader.persistence.repository.ApplicationRepository;
import com.schema.loader.persistence.repository.PageSchemaRepository;
import com.schema.loader.persistence.repository.PageSchemaVersionRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
public class PageSchemaService {

    public record PageReadResult(
            PageSchemaResponse page,
            boolean cacheHit,
            long dbMillis,
            long simulatedDelayMillis
    ) {
    }

    private final PageSchemaReader pageSchemaReader;
    private final PageSchemaWriter pageSchemaWriter;
    private final ApplicationRepository applicationRepository;
    private final PageSchemaRepository pageSchemaRepository;
    private final PageSchemaVersionRepository pageSchemaVersionRepository;
    private final LRUCache<UUID, CachedPage> pageSchemaCache;
    private final long delayMs;

    public PageSchemaService(
            PageSchemaReader pageSchemaReader,
            PageSchemaWriter pageSchemaWriter,
            ApplicationRepository applicationRepository,
            PageSchemaRepository pageSchemaRepository,
            PageSchemaVersionRepository pageSchemaVersionRepository,
            @Qualifier("pageSchemaCache") LRUCache<UUID, CachedPage> pageSchemaCache,
            @Value("${app.storage.delay-ms:1000}") long delayMs) {
        this.pageSchemaReader = pageSchemaReader;
        this.pageSchemaWriter = pageSchemaWriter;
        this.applicationRepository = applicationRepository;
        this.pageSchemaRepository = pageSchemaRepository;
        this.pageSchemaVersionRepository = pageSchemaVersionRepository;
        this.pageSchemaCache = pageSchemaCache;
        this.delayMs = Math.max(0L, delayMs);
    }

    /**
     * Reads a page schema with cache-aside lookup and simulated storage delay on miss.
     * Intentionally NOT @Transactional so no DB transaction, JDBC connection, or cache lock
     * is held during the simulated delay.
     */
    public PageReadResult getPage(UUID id) {
        CachedPage cached = pageSchemaCache.get(id);
        if (cached != null) {
            return new PageReadResult(toResponse(cached), true, 0L, 0L);
        }

        long epoch = pageSchemaCache.currentEpoch();
        long startNs = System.nanoTime();
        CachedPage loaded = pageSchemaReader.loadPage(id);
        long dbMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs);

        long simulatedDelay = applyReadDelay();
        pageSchemaCache.putIfEpoch(id, loaded, epoch);

        return new PageReadResult(toResponse(loaded), false, dbMillis, simulatedDelay);
    }

    @Transactional(readOnly = true)
    public List<PageSchemaSummaryResponse> listSummaries(UUID applicationId) {
        if (!applicationRepository.existsById(applicationId)) {
            throw new ResourceNotFoundException("Application not found: " + applicationId);
        }
        return pageSchemaRepository.findSummariesByApplicationId(applicationId).stream()
                .map(s -> new PageSchemaSummaryResponse(
                        s.getId(),
                        s.getPageName(),
                        s.getPageOrder(),
                        s.getVersion(),
                        s.getUpdatedAt()))
                .toList();
    }

    public PageSchemaResponse updatePage(UUID id, UpdatePageSchemaRequest request) {
        return pageSchemaWriter.updatePage(id, request);
    }

    public RestorePageVersionResponse restoreVersion(
            UUID id,
            int versionNumber,
            RestorePageVersionRequest request) {
        return pageSchemaWriter.restoreVersion(id, versionNumber, request);
    }

    @Transactional(readOnly = true)
    public List<PageSchemaVersionSummaryResponse> listVersions(UUID schemaId) {
        if (!pageSchemaRepository.existsById(schemaId)) {
            throw new ResourceNotFoundException("Page schema not found: " + schemaId);
        }
        return pageSchemaVersionRepository.findSummariesBySchemaId(schemaId).stream()
                .map(v -> new PageSchemaVersionSummaryResponse(
                        v.getId(),
                        v.getVersionNumber(),
                        v.getPageName(),
                        v.getChangeSummary(),
                        v.getCreatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public PageSchemaVersionResponse getVersion(UUID schemaId, int versionNumber) {
        PageSchemaVersionEntity entity = pageSchemaVersionRepository
                .findBySchemaIdAndVersionNumber(schemaId, versionNumber)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Version " + versionNumber + " not found for page schema " + schemaId));
        return new PageSchemaVersionResponse(
                entity.getId(),
                entity.getSchema().getId(),
                entity.getVersionNumber(),
                entity.getPageName(),
                entity.getSchemaSnapshot().deepCopy(),
                entity.getChangeSummary(),
                entity.getCreatedAt()
        );
    }

    private long applyReadDelay() {
        if (delayMs <= 0) {
            return 0L;
        }
        long startNs = System.nanoTime();
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new StorageException("Interrupted during simulated storage read delay", ex);
        }
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs);
    }

    private static PageSchemaResponse toResponse(CachedPage page) {
        return new PageSchemaResponse(
                page.pageId(),
                page.applicationId(),
                page.applicationName(),
                page.pageName(),
                page.pageOrder(),
                page.version(),
                page.schemaJson().deepCopy()
        );
    }
}
