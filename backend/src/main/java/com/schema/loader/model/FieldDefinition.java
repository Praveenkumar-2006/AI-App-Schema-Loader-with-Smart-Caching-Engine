package com.schema.loader.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public class FieldDefinition {

    private String fieldName;
    private String label;
    private String type;
    private Boolean required;

    public FieldDefinition() {
    }

    public FieldDefinition(String fieldName, String label, String type, Boolean required) {
        this.fieldName = fieldName;
        this.label = label;
        this.type = type;
        this.required = required;
    }

    public String getFieldName() {
        return fieldName;
    }

    public void setFieldName(String fieldName) {
        this.fieldName = fieldName;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public Boolean getRequired() {
        return required;
    }

    public void setRequired(Boolean required) {
        this.required = required;
    }
}
