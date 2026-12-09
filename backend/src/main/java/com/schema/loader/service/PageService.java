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
    private final LRUCache<String, Page> lruCache;
    private final PageValidator pageValidator;

    public PageService(StorageService storageService, LRUCache<String, Page> lruCache, PageValidator pageValidator) {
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

    /**
     * Checks the shared LRU cache before reading storage.
     * Never holds the cache lock during the 1,000 ms storage delay.
     * Unknown page IDs throw 404 and are never cached.
     */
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

    /**
     * Validates the update, persists to JSON storage FIRST, and invalidates
     * the cache entry ONLY after persistence succeeds.
     */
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
