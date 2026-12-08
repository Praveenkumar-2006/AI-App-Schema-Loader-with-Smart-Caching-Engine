package com.schema.loader.validation;

import com.schema.loader.model.FieldDefinition;
import com.schema.loader.model.Page;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@Component
public class PageValidator {

    private static final Set<String> ALLOWED_FIELD_TYPES = Set.of(
            "text", "number", "date", "boolean", "email", "select"
    );
    private static final Pattern PAGE_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]+$");

    public List<String> validate(Page page, int index) {
        List<String> errors = new ArrayList<>();
        String prefix = "pages[" + index + "]";

        if (page == null) {
            errors.add(prefix + " must not be null");
            return errors;
        }

        if (!StringUtils.hasText(page.getPageId())) {
            errors.add(prefix + ".pageId must not be empty");
        } else if (!PAGE_ID_PATTERN.matcher(page.getPageId().trim()).matches()) {
            errors.add(prefix + ".pageId must be kebab-case or snake_case (alphanumeric, '-' or '_')");
        }

        if (!StringUtils.hasText(page.getPageName())) {
            errors.add(prefix + ".pageName must not be empty");
        }

        Set<String> fieldNames = new HashSet<>();
        if (page.getFields() == null || page.getFields().isEmpty()) {
            errors.add(prefix + ".fields must contain at least 1 field");
        } else {
            for (int f = 0; f < page.getFields().size(); f++) {
                FieldDefinition field = page.getFields().get(f);
                String fPrefix = prefix + ".fields[" + f + "]";
                if (field == null) {
                    errors.add(fPrefix + " must not be null");
                    continue;
                }
                if (!StringUtils.hasText(field.getFieldName())) {
                    errors.add(fPrefix + ".fieldName must not be empty");
                } else if (!fieldNames.add(field.getFieldName())) {
                    errors.add(fPrefix + ".fieldName '" + field.getFieldName() + "' is duplicated");
                }
                if (!StringUtils.hasText(field.getLabel())) {
                    errors.add(fPrefix + ".label must not be empty");
                }
                if (!StringUtils.hasText(field.getType())
                        || !ALLOWED_FIELD_TYPES.contains(field.getType().toLowerCase())) {
                    errors.add(fPrefix + ".type must be one of " + ALLOWED_FIELD_TYPES);
                }
                if (field.getRequired() == null) {
                    errors.add(fPrefix + ".required must not be null");
                }
            }
        }

        if (page.getRecords() == null) {
            errors.add(prefix + ".records must be an array");
        } else if (!fieldNames.isEmpty()) {
            for (int r = 0; r < page.getRecords().size(); r++) {
                Map<String, Object> record = page.getRecords().get(r);
                String rPrefix = prefix + ".records[" + r + "]";
                if (record == null) {
                    errors.add(rPrefix + " must not be null");
                    continue;
                }
                for (String key : record.keySet()) {
                    if (!fieldNames.contains(key)) {
                        errors.add(rPrefix + " contains unknown field '" + key + "'");
                    }
                }
            }
        }

        return errors;
    }
}
