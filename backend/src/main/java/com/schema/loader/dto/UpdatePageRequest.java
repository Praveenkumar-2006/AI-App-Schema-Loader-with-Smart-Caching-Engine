package com.schema.loader.dto;

import com.schema.loader.model.FieldDefinition;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;
import java.util.Map;

public class UpdatePageRequest {

    @NotBlank(message = "pageName must not be blank")
    private String pageName;

    @NotEmpty(message = "fields must contain at least 1 field")
    private List<FieldDefinition> fields;

    private List<Map<String, Object>> records;

    public UpdatePageRequest() {
    }

    public UpdatePageRequest(String pageName, List<FieldDefinition> fields, List<Map<String, Object>> records) {
        this.pageName = pageName;
        this.fields = fields;
        this.records = records;
    }

    public String getPageName() {
        return pageName;
    }

    public void setPageName(String pageName) {
        this.pageName = pageName;
    }

    public List<FieldDefinition> getFields() {
        return fields;
    }

    public void setFields(List<FieldDefinition> fields) {
        this.fields = fields;
    }

    public List<Map<String, Object>> getRecords() {
        return records;
    }

    public void setRecords(List<Map<String, Object>> records) {
        this.records = records;
    }
}
