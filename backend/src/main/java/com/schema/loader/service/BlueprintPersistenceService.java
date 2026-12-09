package com.schema.loader.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.schema.loader.dto.ApplicationSummaryResponse;
import com.schema.loader.dto.GenerateApplicationResponse;
import com.schema.loader.dto.PageSchemaSummaryResponse;
import com.schema.loader.persistence.entity.ApplicationEntity;
import com.schema.loader.persistence.entity.PageSchemaEntity;
import com.schema.loader.persistence.repository.ApplicationRepository;
import com.schema.loader.persistence.repository.PageSchemaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
public class BlueprintPersistenceService {

    public record PreparedPage(
            String pageName,
            int pageOrder,
            JsonNode schemaJson
    ) {
    }

    private final ApplicationRepository applicationRepository;
    private final PageSchemaRepository pageSchemaRepository;

    public BlueprintPersistenceService(
            ApplicationRepository applicationRepository,
            PageSchemaRepository pageSchemaRepository) {
        this.applicationRepository = applicationRepository;
        this.pageSchemaRepository = pageSchemaRepository;
    }

    @Transactional
    public GenerateApplicationResponse saveApplicationWithPages(
            String name,
            String description,
            String category,
            List<PreparedPage> preparedPages) {
        ApplicationEntity app = new ApplicationEntity();
        app.setName(name);
        app.setDescription(description);
        app.setCategory(category);
        ApplicationEntity savedApp = applicationRepository.saveAndFlush(app);

        List<PageSchemaSummaryResponse> pageSummaries = new ArrayList<>(preparedPages.size());
        Instant lastUpdated = savedApp.getUpdatedAt();

        for (PreparedPage prepared : preparedPages) {
            PageSchemaEntity page = new PageSchemaEntity();
            page.setApplication(savedApp);
            page.setPageName(prepared.pageName());
            page.setPageOrder(prepared.pageOrder());
            page.setSchemaJson(prepared.schemaJson().deepCopy());
            PageSchemaEntity savedPage = pageSchemaRepository.saveAndFlush(page);

            if (savedPage.getUpdatedAt() != null
                    && (lastUpdated == null || savedPage.getUpdatedAt().isAfter(lastUpdated))) {
                lastUpdated = savedPage.getUpdatedAt();
            }

            pageSummaries.add(new PageSchemaSummaryResponse(
                    savedPage.getId(),
                    savedPage.getPageName(),
                    savedPage.getPageOrder(),
                    savedPage.getVersion(),
                    savedPage.getUpdatedAt()
            ));
        }

        ApplicationSummaryResponse appSummary = new ApplicationSummaryResponse(
                savedApp.getId(),
                savedApp.getName(),
                savedApp.getDescription(),
                savedApp.getCategory(),
                pageSummaries.size(),
                lastUpdated
        );

        return new GenerateApplicationResponse(appSummary, pageSummaries);
    }
}
