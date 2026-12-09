package com.schema.loader.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.schema.loader.exception.BlueprintValidationException;
import com.schema.loader.exception.SchemaValidationException;
import com.schema.loader.model.Blueprint;
import com.schema.loader.model.Page;
import com.schema.loader.service.BlueprintPersistenceService.PreparedPage;
import com.schema.loader.validation.BlueprintValidator;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Component
public class BlueprintMapper {

    private final BlueprintValidator blueprintValidator;
    private final ObjectMapper objectMapper;

    public BlueprintMapper(BlueprintValidator blueprintValidator, ObjectMapper objectMapper) {
        this.blueprintValidator = blueprintValidator;
        this.objectMapper = objectMapper;
    }

    public Blueprint parseAndValidate(String rawJson) {
        try {
            return blueprintValidator.parseAndValidate(rawJson);
        } catch (BlueprintValidationException ex) {
            throw new SchemaValidationException(ex.getMessage());
        }
    }

    public List<PreparedPage> validateAndPreparePages(List<Page> pages) {
        if (pages == null || pages.size() != BlueprintValidator.REQUIRED_PAGE_COUNT) {
            int count = pages == null ? 0 : pages.size();
            throw new SchemaValidationException(
                    "Blueprint must contain exactly "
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
                        "Duplicate pageName '" + trimmedPageName + "' in blueprint");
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

    /**
     * Compares two JSON trees with numeric equivalence, significant array order,
     * and insignificant object key order.
     */
    public static boolean jsonTreesEqual(JsonNode a, JsonNode b) {
        if (a == b) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        if (a.isNumber() && b.isNumber()) {
            return a.decimalValue().compareTo(b.decimalValue()) == 0;
        }
        if (a.getNodeType() != b.getNodeType()) {
            return false;
        }
        if (a.isArray()) {
            if (a.size() != b.size()) {
                return false;
            }
            for (int i = 0; i < a.size(); i++) {
                if (!jsonTreesEqual(a.get(i), b.get(i))) {
                    return false;
                }
            }
            return true;
        }
        if (a.isObject()) {
            if (a.size() != b.size()) {
                return false;
            }
            Iterator<Map.Entry<String, JsonNode>> fields = a.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                String key = entry.getKey();
                if (!b.has(key) || !jsonTreesEqual(entry.getValue(), b.get(key))) {
                    return false;
                }
            }
            return true;
        }
        return a.equals(b);
    }
}
