package com.schema.loader.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.schema.loader.ai.AIProviderManager;
import com.schema.loader.dto.GenerateApplicationRequest;
import com.schema.loader.dto.GenerateApplicationResponse;
import com.schema.loader.exception.AIProviderException;
import com.schema.loader.exception.BlueprintValidationException;
import com.schema.loader.exception.ConflictException;
import com.schema.loader.exception.SchemaValidationException;
import com.schema.loader.model.Blueprint;
import com.schema.loader.model.Page;
import com.schema.loader.persistence.repository.ApplicationRepository;
import com.schema.loader.service.BlueprintPersistenceService.PreparedPage;
import com.schema.loader.validation.BlueprintValidator;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Orchestrates AI blueprint generation outside any database transaction,
 * validates the 10-page structure, and delegates persistence to a single
 * transactional unit.
 */
@Service
public class BlueprintGenerationService {

    private final AIProviderManager aiProviderManager;
    private final BlueprintValidator blueprintValidator;
    private final ApplicationRepository applicationRepository;
    private final BlueprintPersistenceService blueprintPersistenceService;
    private final ObjectMapper objectMapper;

    public BlueprintGenerationService(
            AIProviderManager aiProviderManager,
            BlueprintValidator blueprintValidator,
            ApplicationRepository applicationRepository,
            BlueprintPersistenceService blueprintPersistenceService,
            ObjectMapper objectMapper) {
        this.aiProviderManager = aiProviderManager;
        this.blueprintValidator = blueprintValidator;
        this.applicationRepository = applicationRepository;
        this.blueprintPersistenceService = blueprintPersistenceService;
        this.objectMapper = objectMapper;
    }

    public GenerateApplicationResponse generateAndSave(GenerateApplicationRequest request) {
        String trimmedName = request.name().trim();
        if (applicationRepository.existsByNameIgnoreCase(trimmedName)) {
            throw new ConflictException("Application with name '" + trimmedName + "' already exists");
        }

        String rawJson = invokeAiProvider(request.description().trim());
        Blueprint blueprint = parseAndValidateBlueprint(rawJson);
        List<PreparedPage> preparedPages = validateAndPreparePages(blueprint.getPages());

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

    private Blueprint parseAndValidateBlueprint(String rawJson) {
        try {
            return blueprintValidator.parseAndValidate(rawJson);
        } catch (BlueprintValidationException ex) {
            throw new SchemaValidationException(ex.getMessage());
        }
    }

    private List<PreparedPage> validateAndPreparePages(List<Page> pages) {
        if (pages == null || pages.size() != BlueprintValidator.REQUIRED_PAGE_COUNT) {
            int count = pages == null ? 0 : pages.size();
            throw new SchemaValidationException(
                    "Generated blueprint must contain exactly "
                            + BlueprintValidator.REQUIRED_PAGE_COUNT + " pages, found " + count);
        }

        Set<String> seenNames = new HashSet<>();
        List<PreparedPage> prepared = new ArrayList<>(pages.size());

        for (int i = 0; i < pages.size(); i++) {
            Page page = pages.get(i);
            if (page == null || page.getPageName() == null || page.getPageName().isBlank()) {
                throw new SchemaValidationException("pages[" + i + "].pageName must not be blank");
            }
            String trimmedPageName = page.getPageName().trim();
            if (!seenNames.add(trimmedPageName.toLowerCase(Locale.ROOT))) {
                throw new SchemaValidationException(
                        "Duplicate pageName '" + trimmedPageName + "' in generated blueprint");
            }
            if (page.getFields() == null || page.getRecords() == null) {
                throw new SchemaValidationException(
                        "pages[" + i + "] must include fields and records arrays");
            }

            ObjectNode schemaJson = objectMapper.createObjectNode();
            schemaJson.put("pageKey", page.getPageId().trim());
            schemaJson.set("fields", objectMapper.valueToTree(page.getFields()));
            schemaJson.set("records", objectMapper.valueToTree(page.getRecords()));

            prepared.add(new PreparedPage(trimmedPageName, i, schemaJson));
        }

        return prepared;
    }
}
