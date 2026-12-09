package com.schema.loader.service;

import com.schema.loader.cache.CachedPage;
import com.schema.loader.exception.ResourceNotFoundException;
import com.schema.loader.persistence.entity.PageSchemaEntity;
import com.schema.loader.persistence.repository.PageSchemaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class PageSchemaReader {

    private final PageSchemaRepository pageSchemaRepository;

    public PageSchemaReader(PageSchemaRepository pageSchemaRepository) {
        this.pageSchemaRepository = pageSchemaRepository;
    }

    @Transactional(readOnly = true)
    public CachedPage loadPage(UUID id) {
        PageSchemaEntity entity = pageSchemaRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Page schema not found: " + id));
        return new CachedPage(
                entity.getId(),
                entity.getApplication().getId(),
                entity.getApplication().getName(),
                entity.getPageName(),
                entity.getPageOrder(),
                entity.getVersion(),
                entity.getSchemaJson()
        );
    }
}
