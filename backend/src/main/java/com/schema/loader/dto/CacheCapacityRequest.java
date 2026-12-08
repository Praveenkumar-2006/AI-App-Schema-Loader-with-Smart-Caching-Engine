package com.schema.loader.dto;

import jakarta.validation.constraints.NotNull;

public class CacheCapacityRequest {

    @NotNull(message = "capacity must not be null")
    private Integer capacity;

    public CacheCapacityRequest() {
    }

    public CacheCapacityRequest(Integer capacity) {
        this.capacity = capacity;
    }

    public Integer getCapacity() {
        return capacity;
    }

    public void setCapacity(Integer capacity) {
        this.capacity = capacity;
    }
}
