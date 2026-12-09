package com.schema.loader.service;

import com.schema.loader.ai.AIProviderManager;
import com.schema.loader.dto.GenerateApplicationRequest;
import com.schema.loader.dto.GenerateApplicationResponse;
import com.schema.loader.exception.AIProviderException;
import com.schema.loader.exception.ConflictException;
import com.schema.loader.model.Blueprint;
import com.schema.loader.persistence.repository.ApplicationRepository;
import com.schema.loader.service.BlueprintPersistenceService.PreparedPage;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Orchestrates AI blueprint generation outside any database transaction,
 * validates the 10-page structure, and delegates persistence to a single
 * transactional unit.
 */
@Service
public class BlueprintGenerationService {

    private final AIProviderManager aiProviderManager;
    private final BlueprintMapper blueprintMapper;
    private final ApplicationRepository applicationRepository;
    private final BlueprintPersistenceService blueprintPersistenceService;

    public BlueprintGenerationService(
            AIProviderManager aiProviderManager,
            BlueprintMapper blueprintMapper,
            ApplicationRepository applicationRepository,
            BlueprintPersistenceService blueprintPersistenceService) {
        this.aiProviderManager = aiProviderManager;
        this.blueprintMapper = blueprintMapper;
        this.applicationRepository = applicationRepository;
        this.blueprintPersistenceService = blueprintPersistenceService;
    }

    public GenerateApplicationResponse generateAndSave(GenerateApplicationRequest request) {
        String trimmedName = request.name().trim();
        if (applicationRepository.existsByNameIgnoreCase(trimmedName)) {
            throw new ConflictException("Application with name '" + trimmedName + "' already exists");
        }

        String rawJson = invokeAiProvider(request.description().trim());
        Blueprint blueprint = blueprintMapper.parseAndValidate(rawJson);
        List<PreparedPage> preparedPages = blueprintMapper.validateAndPreparePages(blueprint.getPages());

        return blueprintPersistenceService.saveApplicationWithPages(
                trimmedName,
                request.description().trim(),
                request.category(),
                preparedPages
        );
    }

    private String invokeAiProvider(String prompt) {
        try {
            return aiProviderManager.getActiveProvider().generateBlueprint(prompt);
        } catch (AIProviderException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new AIProviderException(
                    "AI provider failed: " + ex.getMessage(),
                    HttpStatus.BAD_GATEWAY,
                    ex
            );
        }
    }
}
