package com.schema.loader.controller;

import com.schema.loader.dto.ApplicationResponse;
import com.schema.loader.dto.ApplicationSummaryResponse;
import com.schema.loader.dto.CreateApplicationRequest;
import com.schema.loader.dto.GenerateApplicationRequest;
import com.schema.loader.dto.GenerateApplicationResponse;
import com.schema.loader.dto.PageSchemaSummaryResponse;
import com.schema.loader.dto.UpdateApplicationRequest;
import com.schema.loader.service.ApplicationService;
import com.schema.loader.service.BlueprintGenerationService;
import com.schema.loader.service.PageSchemaService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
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
@RequestMapping("/api/applications")
public class ApplicationController {

    private final ApplicationService applicationService;
    private final PageSchemaService pageSchemaService;
    private final BlueprintGenerationService blueprintGenerationService;

    public ApplicationController(
            ApplicationService applicationService,
            PageSchemaService pageSchemaService,
            BlueprintGenerationService blueprintGenerationService) {
        this.applicationService = applicationService;
        this.pageSchemaService = pageSchemaService;
        this.blueprintGenerationService = blueprintGenerationService;
    }

    @PostMapping("/generate")
    public ResponseEntity<GenerateApplicationResponse> generateApplication(
            @Valid @RequestBody GenerateApplicationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(blueprintGenerationService.generateAndSave(request));
    }

    @PostMapping
    public ResponseEntity<ApplicationResponse> createApplication(
            @Valid @RequestBody CreateApplicationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(applicationService.createApplication(request));
    }

    @GetMapping
    public ResponseEntity<List<ApplicationSummaryResponse>> listApplications() {
        return ResponseEntity.ok(applicationService.listApplications());
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApplicationResponse> getApplication(@PathVariable("id") UUID id) {
        return ResponseEntity.ok(applicationService.getApplication(id));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApplicationResponse> updateApplication(
            @PathVariable("id") UUID id,
            @Valid @RequestBody UpdateApplicationRequest request) {
        return ResponseEntity.ok(applicationService.updateApplication(id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteApplication(@PathVariable("id") UUID id) {
        applicationService.deleteApplication(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/schemas")
    public ResponseEntity<List<PageSchemaSummaryResponse>> listApplicationSchemas(
            @PathVariable("id") UUID id) {
        return ResponseEntity.ok(pageSchemaService.listSummaries(id));
    }
}
