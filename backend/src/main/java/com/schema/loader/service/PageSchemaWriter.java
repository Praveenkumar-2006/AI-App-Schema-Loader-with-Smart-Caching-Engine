package com.schema.loader.service;

import com.schema.loader.dto.PageSchemaResponse;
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

        if (!Objects.equals(request.version(), entity.getVersion())) {
            throw new ConflictException(
                    "Version conflict: expected " + entity.getVersion() + " but got " + request.version());
        }

        if (request.pageName() == null || request.pageName().isBlank()) {
            throw new SchemaValidationException("pageName must not be blank");
        }
        if (request.schemaJson() == null || !request.schemaJson().isObject()) {
            throw new SchemaValidationException("schemaJson must be a JSON object");
        }

        // Snapshot previous state before mutating the entity
        PageSchemaVersionEntity snapshot = new PageSchemaVersionEntity();
        snapshot.setSchema(entity);
        snapshot.setVersionNumber(entity.getVersion());
        snapshot.setPageName(entity.getPageName());
        snapshot.setSchemaSnapshot(entity.getSchemaJson().deepCopy());
        snapshot.setChangeSummary(request.changeSummary());
        pageSchemaVersionRepository.saveAndFlush(snapshot);

        entity.setPageName(request.pageName().trim());
        entity.setSchemaJson(request.schemaJson().deepCopy());
        PageSchemaEntity saved = pageSchemaRepository.saveAndFlush(entity);

        UUID applicationId = saved.getApplication().getId();
        String applicationName = saved.getApplication().getName();
        PageSchemaResponse response = new PageSchemaResponse(
                saved.getId(),
                applicationId,
                applicationName,
                saved.getPageName(),
                saved.getPageOrder(),
                saved.getVersion(),
                saved.getSchemaJson().deepCopy()
        );

        applicationRepository.touchUpdatedAt(applicationId);
        eventPublisher.publishEvent(new PagesChangedEvent(Set.of(id)));

        return response;
    }
}
