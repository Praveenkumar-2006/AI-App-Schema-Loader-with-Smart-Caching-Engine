package com.schema.loader.persistence;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.schema.loader.persistence.entity.ApplicationEntity;
import com.schema.loader.persistence.entity.PageSchemaEntity;
import com.schema.loader.persistence.entity.PageSchemaVersionEntity;
import com.schema.loader.persistence.repository.ApplicationRepository;
import com.schema.loader.persistence.repository.ApplicationSummaryProjection;
import com.schema.loader.persistence.repository.PageSchemaRepository;
import com.schema.loader.persistence.repository.PageSchemaSummaryProjection;
import com.schema.loader.persistence.repository.PageSchemaVersionRepository;
import com.schema.loader.persistence.repository.PageSchemaVersionSummaryProjection;
import com.schema.loader.support.PostgresIntegrationTest;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PersistenceRepositoriesIntegrationTest extends PostgresIntegrationTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Autowired
    private ApplicationRepository applicationRepository;

    @Autowired
    private PageSchemaRepository pageSchemaRepository;

    @Autowired
    private PageSchemaVersionRepository pageSchemaVersionRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void nestedJsonWithArraysRoundTripsAsParsedTreeAndPopulatesTimestamps() throws Exception {
        ApplicationEntity app = saveApp("Hospital Portal " + UUID.randomUUID(), "Clinical app", "Healthcare");

        JsonNode originalTree = OBJECT_MAPPER.readTree("""
                {
                  "pageId": "patients",
                  "pageName": "Patients",
                  "fields": [
                    { "name": "fullName", "type": "text", "required": true },
                    { "name": "ward", "type": "select", "options": ["ICU", "General", "Pediatrics"] }
                  ],
                  "records": [
                    { "id": 1, "fullName": "Alice", "tags": ["priority", "followup"] },
                    { "id": 2, "fullName": "Bob", "tags": [] }
                  ]
                }
                """);

        PageSchemaEntity schema = new PageSchemaEntity();
        schema.setApplication(app);
        schema.setPageName("Patients");
        schema.setPageOrder(0);
        schema.setSchemaJson(originalTree);

        PageSchemaEntity saved = pageSchemaRepository.saveAndFlush(schema);
        entityManager.clear();

        PageSchemaEntity reloaded = pageSchemaRepository.findById(saved.getId()).orElseThrow();
        assertEquals(originalTree, reloaded.getSchemaJson());
        assertNotNull(reloaded.getCreatedAt());
        assertNotNull(reloaded.getUpdatedAt());
    }

    @Test
    void newPageSchemaStartsAtVersionOneAndIncrementsToTwoOnUpdate() throws Exception {
        ApplicationEntity app = saveApp("Versioning App " + UUID.randomUUID(), null, null);

        PageSchemaEntity schema = new PageSchemaEntity();
        schema.setApplication(app);
        schema.setPageName("Doctors");
        schema.setPageOrder(0);
        schema.setSchemaJson(OBJECT_MAPPER.readTree("{\"fields\":[],\"records\":[]}"));

        PageSchemaEntity inserted = pageSchemaRepository.saveAndFlush(schema);
        assertEquals(1, inserted.getVersion());

        inserted.setSchemaJson(OBJECT_MAPPER.readTree("{\"fields\":[{\"name\":\"npi\",\"type\":\"text\"}],\"records\":[]}"));
        PageSchemaEntity updated = pageSchemaRepository.saveAndFlush(inserted);
        assertEquals(2, updated.getVersion());
    }

    @Test
    void duplicateApplicationNameDifferentCaseThrowsDataIntegrityViolation() {
        String baseName = "Inventory Tracker " + UUID.randomUUID();
        saveApp(baseName, null, null);
        assertTrue(applicationRepository.existsByNameIgnoreCase(baseName.toLowerCase()));

        ApplicationEntity duplicate = new ApplicationEntity();
        duplicate.setName(baseName.toUpperCase());

        assertThrows(DataIntegrityViolationException.class, () -> applicationRepository.saveAndFlush(duplicate));
    }

    @Test
    void duplicatePageNameWithinOneApplicationThrowsDataIntegrityViolation() throws Exception {
        ApplicationEntity app = saveApp("CRM " + UUID.randomUUID(), null, null);
        savePage(app, "Contacts", 0, "{\"fields\":[]}");

        PageSchemaEntity duplicate = new PageSchemaEntity();
        duplicate.setApplication(app);
        duplicate.setPageName("Contacts");
        duplicate.setPageOrder(1);
        duplicate.setSchemaJson(OBJECT_MAPPER.readTree("{\"fields\":[]}"));

        assertThrows(DataIntegrityViolationException.class, () -> pageSchemaRepository.saveAndFlush(duplicate));
    }

    @Test
    void summariesDoNotExposeJsonAndReturnOrderedMetadata() throws Exception {
        ApplicationEntity app = saveApp("Summary App " + UUID.randomUUID(), "Desc", "Ops");
        PageSchemaEntity p1 = savePage(app, "Second", 1, "{\"secret\":\"page1\"}");
        PageSchemaEntity p0 = savePage(app, "First", 0, "{\"secret\":\"page0\"}");

        PageSchemaVersionEntity v1 = new PageSchemaVersionEntity();
        v1.setSchema(p0);
        v1.setVersionNumber(1);
        v1.setPageName("First");
        v1.setSchemaSnapshot(OBJECT_MAPPER.readTree("{\"snapshot\":1}"));
        v1.setChangeSummary("Initial");
        pageSchemaVersionRepository.saveAndFlush(v1);

        PageSchemaVersionEntity v2 = new PageSchemaVersionEntity();
        v2.setSchema(p0);
        v2.setVersionNumber(2);
        v2.setPageName("First");
        v2.setSchemaSnapshot(OBJECT_MAPPER.readTree("{\"snapshot\":2}"));
        v2.setChangeSummary("Added field");
        pageSchemaVersionRepository.saveAndFlush(v2);

        List<PageSchemaSummaryProjection> pageSummaries = pageSchemaRepository.findSummariesByApplicationId(app.getId());
        assertEquals(2, pageSummaries.size());
        assertEquals("First", pageSummaries.get(0).getPageName());
        assertEquals(0, pageSummaries.get(0).getPageOrder());
        assertEquals("Second", pageSummaries.get(1).getPageName());
        assertEquals(1, pageSummaries.get(1).getPageOrder());

        List<String> pageSummaryMethods = Arrays.stream(PageSchemaSummaryProjection.class.getMethods())
                .map(Method::getName)
                .toList();
        assertFalse(pageSummaryMethods.contains("getSchemaJson"));

        assertEquals(List.of(p0.getId(), p1.getId()), pageSchemaRepository.findIdsByApplicationId(app.getId()));
        assertEquals(2L, pageSchemaRepository.countByApplicationId(app.getId()));

        List<PageSchemaVersionSummaryProjection> versionSummaries =
                pageSchemaVersionRepository.findSummariesBySchemaId(p0.getId());
        assertEquals(2, versionSummaries.size());
        assertEquals(2, versionSummaries.get(0).getVersionNumber());
        assertEquals(1, versionSummaries.get(1).getVersionNumber());

        List<String> versionSummaryMethods = Arrays.stream(PageSchemaVersionSummaryProjection.class.getMethods())
                .map(Method::getName)
                .toList();
        assertFalse(versionSummaryMethods.contains("getSchemaSnapshot"));

        PageSchemaVersionEntity foundV1 = pageSchemaVersionRepository
                .findBySchemaIdAndVersionNumber(p0.getId(), 1)
                .orElseThrow();
        assertEquals("Initial", foundV1.getChangeSummary());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void applicationSummaryComputesPageCountLastUpdatedAndDescendingOrder() throws Exception {
        ApplicationEntity olderApp = saveApp("Older App " + UUID.randomUUID(), "Old", "CatA");
        ApplicationEntity newerApp = saveApp("Newer App " + UUID.randomUUID(), "New", "CatB");

        try {
            savePage(olderApp, "Page 1", 0, "{}");
            savePage(olderApp, "Page 2", 1, "{}");

            // Ensure newerApp has a strictly newer updatedAt via touchUpdatedAt in a separate transaction
            Thread.sleep(50);
            Integer touched = transactionTemplate.execute(status -> applicationRepository.touchUpdatedAt(newerApp.getId()));
            assertEquals(1, touched);

            List<ApplicationSummaryProjection> summaries = applicationRepository.findAllSummaries();
            assertTrue(summaries.size() >= 2);

            ApplicationSummaryProjection first = summaries.stream()
                    .filter(s -> s.getId().equals(newerApp.getId()))
                    .findFirst()
                    .orElseThrow();
            ApplicationSummaryProjection second = summaries.stream()
                    .filter(s -> s.getId().equals(olderApp.getId()))
                    .findFirst()
                    .orElseThrow();

            assertEquals(0L, first.getPageCount());
            assertEquals(2L, second.getPageCount());

            int firstIdx = summaries.indexOf(first);
            int secondIdx = summaries.indexOf(second);
            assertTrue(firstIdx < secondIdx, "Newer app should appear before older app");

            Instant firstUpdated = first.getLastUpdated();
            Instant secondUpdated = second.getLastUpdated();
            assertTrue(firstUpdated.isAfter(secondUpdated), "Touched app should have a newer lastUpdated");
        } finally {
            applicationRepository.deleteAllById(List.of(olderApp.getId(), newerApp.getId()));
        }
    }

    @Test
    void deletingApplicationCascadesToPagesAndVersionsInDatabase() throws Exception {
        ApplicationEntity app = saveApp("Cascade App " + UUID.randomUUID(), null, null);
        PageSchemaEntity page = savePage(app, "Overview", 0, "{}");

        PageSchemaVersionEntity version = new PageSchemaVersionEntity();
        version.setSchema(page);
        version.setVersionNumber(1);
        version.setPageName("Overview");
        version.setSchemaSnapshot(OBJECT_MAPPER.readTree("{}"));
        pageSchemaVersionRepository.saveAndFlush(version);

        UUID appId = app.getId();
        UUID pageId = page.getId();

        entityManager.flush();
        entityManager.clear();

        applicationRepository.deleteById(appId);
        entityManager.flush();
        entityManager.clear();

        assertFalse(applicationRepository.findById(appId).isPresent());
        assertEquals(0L, pageSchemaRepository.countByApplicationId(appId));
        assertTrue(pageSchemaVersionRepository.findSummariesBySchemaId(pageId).isEmpty());
    }

    private ApplicationEntity saveApp(String name, String description, String category) {
        ApplicationEntity app = new ApplicationEntity();
        app.setName(name);
        app.setDescription(description);
        app.setCategory(category);
        return applicationRepository.saveAndFlush(app);
    }

    private PageSchemaEntity savePage(ApplicationEntity app, String pageName, int order, String json) throws Exception {
        PageSchemaEntity schema = new PageSchemaEntity();
        schema.setApplication(app);
        schema.setPageName(pageName);
        schema.setPageOrder(order);
        schema.setSchemaJson(OBJECT_MAPPER.readTree(json));
        return pageSchemaRepository.saveAndFlush(schema);
    }
}
