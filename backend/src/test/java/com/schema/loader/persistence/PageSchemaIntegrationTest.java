package com.schema.loader.persistence;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.schema.loader.cache.CachedPage;
import com.schema.loader.cache.LRUCache;
import com.schema.loader.dto.RestorePageVersionRequest;
import com.schema.loader.dto.UpdatePageSchemaRequest;
import com.schema.loader.persistence.entity.ApplicationEntity;
import com.schema.loader.persistence.entity.PageSchemaEntity;
import com.schema.loader.persistence.repository.ApplicationRepository;
import com.schema.loader.persistence.repository.PageSchemaRepository;
import com.schema.loader.persistence.repository.PageSchemaVersionRepository;
import com.schema.loader.service.PageSchemaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.storage.delay-ms=25")
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class PageSchemaIntegrationTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Container
    static final PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:16")
                    .withDatabaseName("schema_loader_web_test")
                    .withUsername("test")
                    .withPassword("test");

    @DynamicPropertySource
    static void registerDatasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.flyway.url", postgres::getJdbcUrl);
        registry.add("spring.flyway.user", postgres::getUsername);
        registry.add("spring.flyway.password", postgres::getPassword);
    }

    @Autowired
    private MockMvc mockMvc;

    @MockitoSpyBean
    private ApplicationRepository applicationRepository;

    @Autowired
    private PageSchemaRepository pageSchemaRepository;

    @Autowired
    private PageSchemaVersionRepository pageSchemaVersionRepository;

    @Autowired
    private PageSchemaService pageSchemaService;

    @Autowired
    @Qualifier("pageSchemaCache")
    private LRUCache<UUID, CachedPage> pageSchemaCache;

    @BeforeEach
    void cleanDatabaseAndCache() {
        pageSchemaCache.clear();
        applicationRepository.deleteAll();
    }

    @Test
    void getSchema_missThenHitSetsHeadersAndSkipsDelayOnHit() throws Exception {
        ApplicationEntity app = createApp("Clinic " + UUID.randomUUID());
        PageSchemaEntity page = createPage(app, "Patients", 0, "{\"fields\":[{\"name\":\"fullName\"}]}");

        mockMvc.perform(get("/api/schemas/{id}", page.getId()))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Cache", "MISS"))
                .andExpect(jsonPath("$.pageName").value("Patients"));

        mockMvc.perform(get("/api/schemas/{id}", page.getId()))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Cache", "HIT"))
                .andExpect(header().string("X-DB-Millis", "0"))
                .andExpect(header().string("X-Simulated-Delay-Millis", "0"))
                .andExpect(jsonPath("$.pageName").value("Patients"));
    }

    @Test
    void updateSchema_createsSnapshotOfPreviousStateIncrementsVersionAndInvalidatesCache() throws Exception {
        ApplicationEntity app = createApp("Hospital " + UUID.randomUUID());
        PageSchemaEntity page = createPage(app, "Patients", 0, "{\"fields\":[{\"name\":\"mrn\"}]}");

        // Warm cache first
        mockMvc.perform(get("/api/schemas/{id}", page.getId()))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Cache", "MISS"));

        // Update with current version 1 -> becomes version 2
        mockMvc.perform(put("/api/schemas/{id}", page.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "pageName": "Patients Directory",
                                  "schemaJson": {"fields": [{"name": "mrn"}, {"name": "dob"}]},
                                  "version": 1,
                                  "changeSummary": "Renamed and added dob"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pageName").value("Patients Directory"))
                .andExpect(jsonPath("$.version").value(2));

        // Stale version 1 -> 409 Conflict
        mockMvc.perform(put("/api/schemas/{id}", page.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "pageName": "Stale Attempt",
                                  "schemaJson": {"fields": []},
                                  "version": 1,
                                  "changeSummary": "stale"
                                }
                                """))
                .andExpect(status().isConflict());

        // Reading again must miss cache (invalidated after commit) and return updated data
        mockMvc.perform(get("/api/schemas/{id}", page.getId()))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Cache", "MISS"))
                .andExpect(jsonPath("$.pageName").value("Patients Directory"))
                .andExpect(jsonPath("$.version").value(2));

        // Version list must not contain snapshot JSON; version 1 snapshot must hold previous name/version
        mockMvc.perform(get("/api/schemas/{id}/versions", page.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].versionNumber").value(1))
                .andExpect(jsonPath("$[0].pageName").value("Patients"))
                .andExpect(content().string(not(containsString("schemaSnapshot"))));

        mockMvc.perform(get("/api/schemas/{id}/versions/1", page.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pageName").value("Patients"))
                .andExpect(jsonPath("$.schemaSnapshot.fields[0].name").value("mrn"));
    }

    @Test
    void rolledBackUpdate_leavesDbAndCacheUnchanged() throws Exception {
        ApplicationEntity app = createApp("Rollback App " + UUID.randomUUID());
        PageSchemaEntity page = createPage(app, "Billing", 0, "{\"fields\":[{\"name\":\"total\"}]}");

        // Cache the page first
        pageSchemaService.getPage(page.getId());
        assertNotNull(pageSchemaCache.get(page.getId()));

        // Force failure AFTER snapshot insert and entity save inside PageSchemaWriter.updatePage
        doThrow(new RuntimeException("Simulated post-snapshot failure"))
                .when(applicationRepository).touchUpdatedAt(app.getId());

        UpdatePageSchemaRequest request = new UpdatePageSchemaRequest(
                "Billing Mutated",
                OBJECT_MAPPER.readTree("{\"fields\":[{\"name\":\"changed\"}]}"),
                1,
                "Should roll back"
        );

        assertThrows(RuntimeException.class, () -> pageSchemaService.updatePage(page.getId(), request));

        PageSchemaEntity dbPage = pageSchemaRepository.findById(page.getId()).orElseThrow();
        assertEquals("Billing", dbPage.getPageName());
        assertEquals(1, dbPage.getVersion());
        assertEquals(0, pageSchemaVersionRepository.findSummariesBySchemaId(page.getId()).size());

        CachedPage stillCached = pageSchemaCache.get(page.getId());
        assertNotNull(stillCached);
        assertEquals("Billing", stillCached.pageName());
        assertEquals(1, stillCached.version());
    }

    @Test
    void deletingApplication_evictsAllCachedPages() throws Exception {
        ApplicationEntity app = createApp("Delete App " + UUID.randomUUID());
        PageSchemaEntity p1 = createPage(app, "Page 1", 0, "{}");
        PageSchemaEntity p2 = createPage(app, "Page 2", 1, "{}");

        pageSchemaService.getPage(p1.getId());
        pageSchemaService.getPage(p2.getId());
        assertNotNull(pageSchemaCache.get(p1.getId()));
        assertNotNull(pageSchemaCache.get(p2.getId()));

        mockMvc.perform(delete("/api/applications/{id}", app.getId()))
                .andExpect(status().isNoContent());

        assertNull(pageSchemaCache.get(p1.getId()));
        assertNull(pageSchemaCache.get(p2.getId()));
    }

    @Test
    void samePageNameInTwoApplications_usesSeparateCacheKeys() throws Exception {
        ApplicationEntity app1 = createApp("App Alpha " + UUID.randomUUID());
        ApplicationEntity app2 = createApp("App Beta " + UUID.randomUUID());
        PageSchemaEntity p1 = createPage(app1, "Patients", 0, "{\"source\":\"alpha\"}");
        PageSchemaEntity p2 = createPage(app2, "Patients", 0, "{\"source\":\"beta\"}");

        var r1 = pageSchemaService.getPage(p1.getId());
        var r2 = pageSchemaService.getPage(p2.getId());

        assertEquals("alpha", r1.page().schemaJson().get("source").asText());
        assertEquals("beta", r2.page().schemaJson().get("source").asText());
        assertNotNull(pageSchemaCache.get(p1.getId()));
        assertNotNull(pageSchemaCache.get(p2.getId()));
    }

    @Test
    void summaryEndpoints_neverContainSchemaJson() throws Exception {
        ApplicationEntity app = createApp("Summary App " + UUID.randomUUID());
        createPage(app, "Patients", 0, "{\"secretMarker\":\"should-not-leak\"}");

        mockMvc.perform(get("/api/applications"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("should-not-leak"))))
                .andExpect(content().string(not(containsString("schemaJson"))));

        mockMvc.perform(get("/api/applications/{id}/schemas", app.getId()))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("should-not-leak"))))
                .andExpect(content().string(not(containsString("schemaJson"))));
    }

    @Test
    void restoreVersion_appendsHistorySupportsRedoEvictsCacheAndHandlesErrors() throws Exception {
        ApplicationEntity app = createApp("Restore App " + UUID.randomUUID());
        PageSchemaEntity page = createPage(app, "Patients", 0, "{\"fields\":[{\"name\":\"v1\"}]}");
        UUID pageId = page.getId();

        // Edit twice -> live version 3, snapshots 1 and 2
        mockMvc.perform(put("/api/schemas/{id}", pageId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pageName\":\"Patients v2\",\"schemaJson\":{\"fields\":[{\"name\":\"v2\"}]},\"version\":1,\"changeSummary\":\"edit 1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2));

        mockMvc.perform(put("/api/schemas/{id}", pageId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pageName\":\"Patients v3\",\"schemaJson\":{\"fields\":[{\"name\":\"v3\"}]},\"version\":2,\"changeSummary\":\"edit 2\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(3));

        // Warm cache at v3
        mockMvc.perform(get("/api/schemas/{id}", pageId))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Cache", "MISS"));
        assertNotNull(pageSchemaCache.get(pageId));

        // Restore version 1 (without changeSummary -> default summary)
        mockMvc.perform(post("/api/schemas/{id}/versions/1/restore", pageId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pageName").value("Patients"))
                .andExpect(jsonPath("$.version").value(4))
                .andExpect(jsonPath("$.restoredFromVersion").value(1))
                .andExpect(jsonPath("$.previousVersion").value(3));

        // Cache was evicted on commit -> next read is MISS, then HIT, with v1 content
        mockMvc.perform(get("/api/schemas/{id}", pageId))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Cache", "MISS"))
                .andExpect(jsonPath("$.pageName").value("Patients"))
                .andExpect(jsonPath("$.version").value(4))
                .andExpect(jsonPath("$.schemaJson.fields[0].name").value("v1"));

        mockMvc.perform(get("/api/schemas/{id}", pageId))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Cache", "HIT"));

        // Snapshots 1, 2, and 3 all exist; snapshot 3 holds pre-restore v3 content
        mockMvc.perform(get("/api/schemas/{id}/versions/3", pageId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pageName").value("Patients v3"))
                .andExpect(jsonPath("$.schemaSnapshot.fields[0].name").value("v3"));

        // Redo (restore 3) -> live version 5 with v3 content and default summary in history
        mockMvc.perform(post("/api/schemas/{id}/versions/3/restore", pageId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":4}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pageName").value("Patients v3"))
                .andExpect(jsonPath("$.version").value(5))
                .andExpect(jsonPath("$.restoredFromVersion").value(3))
                .andExpect(jsonPath("$.previousVersion").value(4));

        // History list shows default summaries: snapshot 4 ("Restored from version 3") and snapshot 3 ("Restored from version 1")
        mockMvc.perform(get("/api/schemas/{id}/versions", pageId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].versionNumber").value(4))
                .andExpect(jsonPath("$[0].changeSummary").value("Restored from version 3"))
                .andExpect(jsonPath("$[1].versionNumber").value(3))
                .andExpect(jsonPath("$[1].changeSummary").value("Restored from version 1"));

        // Stale version -> 409 and writes no snapshot
        mockMvc.perform(post("/api/schemas/{id}/versions/1/restore", pageId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":4}"))
                .andExpect(status().isConflict());
        assertEquals(4, pageSchemaVersionRepository.findSummariesBySchemaId(pageId).size());

        // Unknown n -> 404
        mockMvc.perform(post("/api/schemas/{id}/versions/99/restore", pageId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":5}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void restoreVersion_nameCollisionReturns409WithoutWritingSnapshotOrBumpingVersion() throws Exception {
        ApplicationEntity app = createApp("Collision App " + UUID.randomUUID());
        PageSchemaEntity pageA = createPage(app, "Original", 0, "{\"v\":1}");
        createPage(app, "Other", 1, "{}");

        // Rename pageA to "Renamed" -> version 2, snapshot 1 holds "Original"
        mockMvc.perform(put("/api/schemas/{id}", pageA.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pageName\":\"Renamed\",\"schemaJson\":{\"v\":2},\"version\":1}"))
                .andExpect(status().isOk());

        // Rename "Other" to "Original" so restoring snapshot 1 on pageA would collide
        PageSchemaEntity other = pageSchemaRepository.findById(
                pageSchemaRepository.findIdsByApplicationId(app.getId()).get(1)).orElseThrow();
        mockMvc.perform(put("/api/schemas/{id}", other.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pageName\":\"Original\",\"schemaJson\":{},\"version\":1}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/schemas/{id}/versions/1/restore", pageA.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":2}"))
                .andExpect(status().isConflict());

        PageSchemaEntity reloaded = pageSchemaRepository.findById(pageA.getId()).orElseThrow();
        assertEquals("Renamed", reloaded.getPageName());
        assertEquals(2, reloaded.getVersion());
        assertEquals(1, pageSchemaVersionRepository.findSummariesBySchemaId(pageA.getId()).size());
    }

    @Test
    void restoreVersion_forcedFailureInsideTransactionLeavesHistoryAndCacheUnchanged() throws Exception {
        ApplicationEntity app = createApp("Restore Rollback " + UUID.randomUUID());
        PageSchemaEntity page = createPage(app, "Billing", 0, "{\"v\":1}");
        UUID pageId = page.getId();

        // Edit once -> live version 2, snapshot 1
        mockMvc.perform(put("/api/schemas/{id}", pageId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pageName\":\"Billing v2\",\"schemaJson\":{\"v\":2},\"version\":1}"))
                .andExpect(status().isOk());

        // Warm cache at v2
        pageSchemaService.getPage(pageId);
        assertNotNull(pageSchemaCache.get(pageId));

        doThrow(new RuntimeException("Simulated post-snapshot failure"))
                .when(applicationRepository).touchUpdatedAt(app.getId());

        assertThrows(RuntimeException.class, () ->
                pageSchemaService.restoreVersion(pageId, 1, new RestorePageVersionRequest(2, null)));

        PageSchemaEntity dbPage = pageSchemaRepository.findById(pageId).orElseThrow();
        assertEquals("Billing v2", dbPage.getPageName());
        assertEquals(2, dbPage.getVersion());
        assertEquals(1, pageSchemaVersionRepository.findSummariesBySchemaId(pageId).size());

        CachedPage stillCached = pageSchemaCache.get(pageId);
        assertNotNull(stillCached);
        assertEquals("Billing v2", stillCached.pageName());
        assertEquals(2, stillCached.version());
    }

    @Test
    void cacheEndpoints_reflectPageSchemaCacheAndShrinkCapacityEvictsLru() throws Exception {
        ApplicationEntity app = createApp("Cache API App " + UUID.randomUUID());
        PageSchemaEntity p1 = createPage(app, "Patients", 0, "{}");
        PageSchemaEntity p2 = createPage(app, "Doctors", 1, "{}");
        PageSchemaEntity p3 = createPage(app, "Billing", 2, "{}");

        // Ensure capacity starts at 4
        mockMvc.perform(put("/api/cache/capacity")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"capacity\":4}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maxCapacity").value(100));

        mockMvc.perform(get("/api/schemas/{id}", p1.getId())).andExpect(status().isOk());
        mockMvc.perform(get("/api/schemas/{id}", p2.getId())).andExpect(status().isOk());
        mockMvc.perform(get("/api/schemas/{id}", p3.getId())).andExpect(status().isOk());

        mockMvc.perform(get("/api/cache/pages"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pages.length()").value(3))
                .andExpect(jsonPath("$.pages[0].applicationName").value(app.getName()))
                .andExpect(jsonPath("$.pages[0].pageName").value("Billing"))
                .andExpect(jsonPath("$.pages[0].position").value("MRU"))
                .andExpect(jsonPath("$.pages[2].pageName").value("Patients"))
                .andExpect(jsonPath("$.pages[2].position").value("LRU"));

        mockMvc.perform(put("/api/cache/capacity")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"capacity\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.capacity").value(2))
                .andExpect(jsonPath("$.currentSize").value(2))
                .andExpect(jsonPath("$.evictions").value(1));

        mockMvc.perform(put("/api/cache/capacity")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"capacity\":101}"))
                .andExpect(status().isBadRequest());
    }

    private ApplicationEntity createApp(String name) {
        ApplicationEntity app = new ApplicationEntity();
        app.setName(name);
        app.setDescription("Test app");
        app.setCategory("Test");
        return applicationRepository.saveAndFlush(app);
    }

    private PageSchemaEntity createPage(ApplicationEntity app, String pageName, int order, String json) throws Exception {
        PageSchemaEntity page = new PageSchemaEntity();
        page.setApplication(app);
        page.setPageName(pageName);
        page.setPageOrder(order);
        JsonNode node = OBJECT_MAPPER.readTree(json);
        page.setSchemaJson(node);
        return pageSchemaRepository.saveAndFlush(page);
    }
}
