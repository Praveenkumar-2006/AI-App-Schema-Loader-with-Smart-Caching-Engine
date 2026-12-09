package com.schema.loader.service;

import com.schema.loader.dto.ApplicationResponse;
import com.schema.loader.dto.ApplicationSummaryResponse;
import com.schema.loader.dto.CreateApplicationRequest;
import com.schema.loader.dto.UpdateApplicationRequest;
import com.schema.loader.event.PagesChangedEvent;
import com.schema.loader.exception.ConflictException;
import com.schema.loader.exception.ResourceNotFoundException;
import com.schema.loader.persistence.entity.ApplicationEntity;
import com.schema.loader.persistence.repository.ApplicationRepository;
import com.schema.loader.persistence.repository.PageSchemaRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class ApplicationService {

    private final ApplicationRepository applicationRepository;
    private final PageSchemaRepository pageSchemaRepository;
    private final ApplicationEventPublisher eventPublisher;

    public ApplicationService(
            ApplicationRepository applicationRepository,
            PageSchemaRepository pageSchemaRepository,
            ApplicationEventPublisher eventPublisher) {
        this.applicationRepository = applicationRepository;
        this.pageSchemaRepository = pageSchemaRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public ApplicationResponse createApplication(CreateApplicationRequest request) {
        String trimmedName = request.name().trim();
        if (applicationRepository.existsByNameIgnoreCase(trimmedName)) {
            throw new ConflictException("Application with name '" + trimmedName + "' already exists");
        }

        ApplicationEntity entity = new ApplicationEntity();
        entity.setName(trimmedName);
        entity.setDescription(request.description());
        entity.setCategory(request.category());
        ApplicationEntity saved = applicationRepository.saveAndFlush(entity);

        return toResponse(saved, 0L);
    }

    @Transactional(readOnly = true)
    public List<ApplicationSummaryResponse> listApplications() {
        return applicationRepository.findAllSummaries().stream()
                .map(s -> new ApplicationSummaryResponse(
                        s.getId(),
                        s.getName(),
                        s.getDescription(),
                        s.getCategory(),
                        s.getPageCount(),
                        s.getLastUpdated()))
                .toList();
    }

    @Transactional(readOnly = true)
    public ApplicationResponse getApplication(UUID id) {
        ApplicationEntity entity = applicationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Application not found: " + id));
        long pageCount = pageSchemaRepository.countByApplicationId(id);
        return toResponse(entity, pageCount);
    }

    @Transactional
    public ApplicationResponse updateApplication(UUID id, UpdateApplicationRequest request) {
        ApplicationEntity entity = applicationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Application not found: " + id));

        String trimmedName = request.name().trim();
        if (!entity.getName().equalsIgnoreCase(trimmedName)
                && applicationRepository.existsByNameIgnoreCase(trimmedName)) {
            throw new ConflictException("Application with name '" + trimmedName + "' already exists");
        }

        entity.setName(trimmedName);
        entity.setDescription(request.description());
        entity.setCategory(request.category());
        ApplicationEntity saved = applicationRepository.saveAndFlush(entity);
        long pageCount = pageSchemaRepository.countByApplicationId(id);
        return toResponse(saved, pageCount);
    }

    @Transactional
    public void deleteApplication(UUID id) {
        if (!applicationRepository.existsById(id)) {
            throw new ResourceNotFoundException("Application not found: " + id);
        }
        List<UUID> pageIds = pageSchemaRepository.findIdsByApplicationId(id);
        applicationRepository.deleteById(id);
        applicationRepository.flush();
        if (!pageIds.isEmpty()) {
            eventPublisher.publishEvent(new PagesChangedEvent(Set.copyOf(pageIds)));
        }
    }

    private static ApplicationResponse toResponse(ApplicationEntity entity, long pageCount) {
        return new ApplicationResponse(
                entity.getId(),
                entity.getName(),
                entity.getDescription(),
                entity.getCategory(),
                pageCount,
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
