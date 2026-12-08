package com.schema.loader.controller;

import com.schema.loader.dto.CacheCapacityRequest;
import com.schema.loader.dto.CachePagesResponse;
import com.schema.loader.dto.CacheStatsResponse;
import com.schema.loader.service.CacheService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/cache")
public class CacheController {

    private final CacheService cacheService;

    public CacheController(CacheService cacheService) {
        this.cacheService = cacheService;
    }

    @GetMapping("/stats")
    public ResponseEntity<CacheStatsResponse> getStats() {
        return ResponseEntity.ok(cacheService.getStats());
    }

    @GetMapping("/pages")
    public ResponseEntity<CachePagesResponse> getCachedPages() {
        return ResponseEntity.ok(cacheService.getCachedPages());
    }

    @PutMapping("/capacity")
    public ResponseEntity<CacheStatsResponse> updateCapacity(@Valid @RequestBody CacheCapacityRequest request) {
        return ResponseEntity.ok(cacheService.resizeCapacity(request.getCapacity()));
    }
}
