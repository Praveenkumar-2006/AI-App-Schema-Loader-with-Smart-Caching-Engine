package com.schema.loader.model;

import java.util.List;

public class Blueprint {

    private String appName;
    private String description;
    private List<Page> pages;

    public Blueprint() {
    }

    public Blueprint(String appName, String description, List<Page> pages) {
        this.appName = appName;
        this.description = description;
        this.pages = pages;
    }

    public String getAppName() {
        return appName;
    }

    public void setAppName(String appName) {
        this.appName = appName;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public List<Page> getPages() {
        return pages;
    }

    public void setPages(List<Page> pages) {
        this.pages = pages;
    }
}
