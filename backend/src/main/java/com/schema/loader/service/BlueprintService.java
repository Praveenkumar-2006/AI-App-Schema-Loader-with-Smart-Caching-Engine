package com.schema.loader.service;

import com.schema.loader.ai.AIProviderManager;
import com.schema.loader.cache.LRUCache;
import com.schema.loader.model.Blueprint;
import com.schema.loader.model.Page;
import com.schema.loader.validation.BlueprintValidator;
import org.springframework.stereotype.Service;

@Service
public class BlueprintService {

    private final AIProviderManager aiProviderManager;
    private final BlueprintValidator blueprintValidator;
    private final StorageService storageService;
    private final LRUCache<String, Page> lruCache;

    public BlueprintService(
            AIProviderManager aiProviderManager,
            BlueprintValidator blueprintValidator,
            StorageService storageService,
            LRUCache<String, Page> lruCache) {
        this.aiProviderManager = aiProviderManager;
        this.blueprintValidator = blueprintValidator;
        this.storageService = storageService;
        this.lruCache = lruCache;
    }

    /**
     * Generates a blueprint via the active AI provider, validates it in Java,
     * and persists it only if validation succeeds.
     */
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
