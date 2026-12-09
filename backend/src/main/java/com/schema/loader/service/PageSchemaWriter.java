package com.schema.loader.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.schema.loader.dto.PageSchemaResponse;
import com.schema.loader.dto.RestorePageVersionRequest;
import com.schema.loader.dto.RestorePageVersionResponse;
import com.schema.loader.dto.UpdatePageSchemaRequest;
import com.schema.loader.event.PagesChangedEvent;
import com.schema.loader.exception.ConflictException;
import com.schema.loader.exception.ResourceNotFoundException;
import com.schema.loader.exception.SchemaValidationException;
import com.schema.loader.persistence.entity.PageSchemaEntity;
import com.schema.loader.persistence.entity.PageSchemaVersionEntity;
import com.schema.loader.persistence.repository.ApplicationRepository;
import com.schema.loader.persistence.repository.PageSchemaRepository;
import com.schema.loader.persistence.repository.PageSchemaVersionRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
public class PageSchemaWriter {

    private final PageSchemaRepository pageSchemaRepository;
    private final PageSchemaVersionRepository pageSchemaVersionRepository;
    private final ApplicationRepository applicationRepository;
    private final ApplicationEventPublisher eventPublisher;

    public PageSchemaWriter(
            PageSchemaRepository pageSchemaRepository,
            PageSchemaVersionRepository pageSchemaVersionRepository,
            ApplicationRepository applicationRepository,
            ApplicationEventPublisher eventPublisher) {
        this.pageSchemaRepository = pageSchemaRepository;
        this.pageSchemaVersionRepository = pageSchemaVersionRepository;
        this.applicationRepository = applicationRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public PageSchemaResponse updatePage(UUID id, UpdatePageSchemaRequest request) {
        PageSchemaEntity entity = pageSchemaRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Page schema not found: " + id));

        UUID applicationId = entity.getApplication().getId();
        String applicationName = entity.getApplication().getName();

        PageSchemaEntity saved = applyUpdate(
                entity,
                applicationId,
                request.version(),
                request.pageName(),
                request.schemaJson(),
                request.changeSummary()
        );

        return new PageSchemaResponse(
                saved.getId(),
                applicationId,
                applicationName,
                saved.getPageName(),
                saved.getPageOrder(),
                saved.getVersion(),
                saved.getSchemaJson().deepCopy()
        );
    }

    @Transactional
    public RestorePageVersionResponse restoreVersion(
            UUID id,
            int targetVersionNumber,
            RestorePageVersionRequest request) {
        PageSchemaEntity entity = pageSchemaRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Page schema not found: " + id));

        PageSchemaVersionEntity targetSnapshot = pageSchemaVersionRepository
                .findBySchemaIdAndVersionNumber(id, targetVersionNumber)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Version " + targetVersionNumber + " not found for page schema " + id));

        int previousVersion = entity.getVersion();
        UUID applicationId = entity.getApplication().getId();
        String summary = (request.changeSummary() == null || request.changeSummary().isBlank())
                ? "Restored from version " + targetVersionNumber
                : request.changeSummary().trim();

        PageSchemaEntity saved = applyUpdate(
                entity,
                applicationId,
                request.version(),
                targetSnapshot.getPageName(),
                targetSnapshot.getSchemaSnapshot(),
                summary
        );

        return new RestorePageVersionResponse(
                saved.getId(),
                saved.getPageName(),
                saved.getPageOrder(),
                saved.getVersion(),
                saved.getUpdatedAt(),
                targetVersionNumber,
                previousVersion
        );
    }

    private PageSchemaEntity applyUpdate(
            PageSchemaEntity entity,
            UUID applicationId,
            Integer expectedVersion,
            String rawPageName,
            JsonNode newSchemaJson,
            String changeSummary) {
        if (!Objects.equals(expectedVersion, entity.getVersion())) {
            throw new ConflictException(
                    "Version conflict: expected " + entity.getVersion() + " but got " + expectedVersion);
        }

        if (rawPageName == null || rawPageName.isBlank()) {
            throw new SchemaValidationException("pageName must not be blank");
        }
        if (newSchemaJson == null || !newSchemaJson.isObject()) {
            throw new SchemaValidationException("schemaJson must be a JSON object");
        }

        String trimmedName = rawPageName.trim();
        if (!trimmedName.equals(entity.getPageName())
                && pageSchemaRepository.existsByApplicationIdAndPageNameAndIdNot(
                        applicationId, trimmedName, entity.getId())) {
            throw new ConflictException(
                    "A page named '" + trimmedName + "' already exists in this application");
        }

        // Snapshot previous state before mutating the entity
        PageSchemaVersionEntity snapshot = new PageSchemaVersionEntity();
        snapshot.setSchema(entity);
        snapshot.setVersionNumber(entity.getVersion());
        snapshot.setPageName(entity.getPageName());
        snapshot.setSchemaSnapshot(entity.getSchemaJson().deepCopy());
        snapshot.setChangeSummary(changeSummary);
        pageSchemaVersionRepository.saveAndFlush(snapshot);

        entity.setPageName(trimmedName);
        entity.setSchemaJson(newSchemaJson.deepCopy());
        PageSchemaEntity saved = pageSchemaRepository.saveAndFlush(entity);

        applicationRepository.touchUpdatedAt(applicationId);
        eventPublisher.publishEvent(new PagesChangedEvent(Set.of(saved.getId())));

        return saved;
    }
}
