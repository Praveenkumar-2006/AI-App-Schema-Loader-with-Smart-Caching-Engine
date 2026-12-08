package com.schema.loader.model;

import java.util.List;
import java.util.Map;

public class Page {

    private String pageId;
    private String pageName;
    private List<FieldDefinition> fields;
    private List<Map<String, Object>> records;

    public Page() {
    }

    public Page(String pageId, String pageName, List<FieldDefinition> fields, List<Map<String, Object>> records) {
        this.pageId = pageId;
        this.pageName = pageName;
        this.fields = fields;
        this.records = records;
    }

    public String getPageId() {
        return pageId;
    }

    public void setPageId(String pageId) {
        this.pageId = pageId;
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
