package com.schema.loader.controller;

import com.schema.loader.dto.PageSchemaResponse;
import com.schema.loader.dto.PageSchemaVersionResponse;
import com.schema.loader.dto.PageSchemaVersionSummaryResponse;
import com.schema.loader.dto.RestorePageVersionRequest;
import com.schema.loader.dto.RestorePageVersionResponse;
import com.schema.loader.dto.UpdatePageSchemaRequest;
import com.schema.loader.service.PageSchemaService;
import com.schema.loader.service.PageSchemaService.PageReadResult;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/schemas")
public class PageSchemaController {

    private final PageSchemaService pageSchemaService;

    public PageSchemaController(PageSchemaService pageSchemaService) {
        this.pageSchemaService = pageSchemaService;
    }

    @GetMapping("/{id}")
    public ResponseEntity<PageSchemaResponse> getSchema(@PathVariable("id") UUID id) {
        PageReadResult result = pageSchemaService.getPage(id);
        return ResponseEntity.ok()
                .header("X-Cache", result.cacheHit() ? "HIT" : "MISS")
                .header("X-DB-Millis", Long.toString(result.dbMillis()))
                .header("X-Simulated-Delay-Millis", Long.toString(result.simulatedDelayMillis()))
                .body(result.page());
    }

    @PutMapping("/{id}")
    public ResponseEntity<PageSchemaResponse> updateSchema(
            @PathVariable("id") UUID id,
            @Valid @RequestBody UpdatePageSchemaRequest request) {
        return ResponseEntity.ok(pageSchemaService.updatePage(id, request));
    }

    @GetMapping("/{id}/versions")
    public ResponseEntity<List<PageSchemaVersionSummaryResponse>> listVersions(
            @PathVariable("id") UUID id) {
        return ResponseEntity.ok(pageSchemaService.listVersions(id));
    }

    @GetMapping("/{id}/versions/{n}")
    public ResponseEntity<PageSchemaVersionResponse> getVersion(
            @PathVariable("id") UUID id,
            @PathVariable("n") int versionNumber) {
        return ResponseEntity.ok(pageSchemaService.getVersion(id, versionNumber));
    }

    @PostMapping("/{id}/versions/{n}/restore")
    public ResponseEntity<RestorePageVersionResponse> restoreVersion(
            @PathVariable("id") UUID id,
            @PathVariable("n") int versionNumber,
            @Valid @RequestBody RestorePageVersionRequest request) {
        return ResponseEntity.ok(pageSchemaService.restoreVersion(id, versionNumber, request));
    }
}
