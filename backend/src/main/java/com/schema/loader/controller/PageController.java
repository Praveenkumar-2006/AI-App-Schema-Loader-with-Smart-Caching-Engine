package com.schema.loader.controller;

import com.schema.loader.dto.PageSummary;
import com.schema.loader.dto.UpdatePageRequest;
import com.schema.loader.model.Page;
import com.schema.loader.service.PageService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/pages")
public class PageController {

    private final PageService pageService;

    public PageController(PageService pageService) {
        this.pageService = pageService;
    }

    @GetMapping
    public ResponseEntity<List<PageSummary>> listPages() {
        return ResponseEntity.ok(pageService.listPages());
    }

    @GetMapping("/{id}")
    public ResponseEntity<Page> getPageById(@PathVariable("id") String id) {
        return ResponseEntity.ok(pageService.getPageById(id));
    }

    @PutMapping("/{id}")
    public ResponseEntity<Page> updatePage(
            @PathVariable("id") String id,
            @Valid @RequestBody UpdatePageRequest request) {
        return ResponseEntity.ok(pageService.updatePage(id, request));
    }
}
