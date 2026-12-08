package com.schema.loader.controller;

import com.schema.loader.dto.GenerateBlueprintRequest;
import com.schema.loader.model.Blueprint;
import com.schema.loader.service.BlueprintService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/blueprints")
public class BlueprintController {

    private final BlueprintService blueprintService;

    public BlueprintController(BlueprintService blueprintService) {
        this.blueprintService = blueprintService;
    }

    @PostMapping("/generate")
    public ResponseEntity<Blueprint> generateBlueprint(@Valid @RequestBody GenerateBlueprintRequest request) {
        Blueprint blueprint = blueprintService.generateAndSave(request.getPrompt());
        return ResponseEntity.ok(blueprint);
    }

    @GetMapping
    public ResponseEntity<Blueprint> getBlueprint() {
        return ResponseEntity.ok(blueprintService.getBlueprint());
    }
}
