package com.schema.loader.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.schema.loader.exception.BlueprintValidationException;
import com.schema.loader.model.Blueprint;
import com.schema.loader.model.FieldDefinition;
import com.schema.loader.model.Page;
import com.schema.loader.validation.BlueprintValidator;
import com.schema.loader.validation.PageValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BlueprintValidatorTest {

    private ObjectMapper objectMapper;
    private BlueprintValidator validator;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        validator = new BlueprintValidator(objectMapper, new PageValidator());
    }

    @Test
    void parseAndValidate_validTenPageBlueprint_passes() throws Exception {
        Blueprint valid = buildValidBlueprint(10);
        String json = objectMapper.writeValueAsString(valid);

        Blueprint parsed = validator.parseAndValidate(json);

        assertEquals("Hospital App", parsed.getAppName());
        assertEquals(10, parsed.getPages().size());
    }

    @Test
    void parseAndValidate_invalidJson_throwsValidationException() {
        assertThrows(BlueprintValidationException.class, () -> validator.parseAndValidate("{not-json"));
    }

    @Test
    void parseAndValidate_missingRootKeys_throwsValidationException() {
        assertThrows(BlueprintValidationException.class, () -> validator.parseAndValidate("{\"appName\":\"OnlyName\"}"));
    }

    @Test
    void validate_ninePages_throwsValidationException() {
        Blueprint ninePages = buildValidBlueprint(9);
        assertThrows(BlueprintValidationException.class, () -> validator.validate(ninePages));
    }

    @Test
    void validate_duplicatePageId_throwsValidationException() {
        Blueprint bp = buildValidBlueprint(10);
        bp.getPages().get(1).setPageId(bp.getPages().get(0).getPageId());

        assertThrows(BlueprintValidationException.class, () -> validator.validate(bp));
    }

    @Test
    void validate_emptyPageName_throwsValidationException() {
        Blueprint bp = buildValidBlueprint(10);
        bp.getPages().get(0).setPageName("   ");

        assertThrows(BlueprintValidationException.class, () -> validator.validate(bp));
    }

    @Test
    void validate_emptyFields_throwsValidationException() {
        Blueprint bp = buildValidBlueprint(10);
        bp.getPages().get(0).setFields(List.of());

        assertThrows(BlueprintValidationException.class, () -> validator.validate(bp));
    }

    @Test
    void validate_invalidFieldType_throwsValidationException() {
        Blueprint bp = buildValidBlueprint(10);
        bp.getPages().get(0).getFields().get(0).setType("unknown_type");

        assertThrows(BlueprintValidationException.class, () -> validator.validate(bp));
    }

    @Test
    void validate_nullRecords_throwsValidationException() {
        Blueprint bp = buildValidBlueprint(10);
        bp.getPages().get(0).setRecords(null);

        assertThrows(BlueprintValidationException.class, () -> validator.validate(bp));
    }

    @Test
    void validate_recordWithUnknownFieldKey_throwsValidationException() {
        Blueprint bp = buildValidBlueprint(10);
        bp.getPages().get(0).setRecords(List.of(Map.of("nonExistentKey", "val")));

        assertThrows(BlueprintValidationException.class, () -> validator.validate(bp));
    }

    private Blueprint buildValidBlueprint(int pageCount) {
        List<Page> pages = new ArrayList<>();
        for (int i = 1; i <= pageCount; i++) {
            List<FieldDefinition> fields = List.of(
                    new FieldDefinition("id", "ID", "number", true),
                    new FieldDefinition("name", "Name", "text", true)
            );
            List<Map<String, Object>> records = List.of(
                    Map.of("id", i, "name", "Item " + i + "A"),
                    Map.of("id", i + 10, "name", "Item " + i + "B"),
                    Map.of("id", i + 20, "name", "Item " + i + "C")
            );
            pages.add(new Page("page_" + i, "Page " + i, fields, records));
        }
        return new Blueprint("Hospital App", "Hospital management system", pages);
    }
}
