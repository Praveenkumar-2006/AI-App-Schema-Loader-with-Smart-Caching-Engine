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
