package com.schema.loader.persistence;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.schema.loader.cache.CachedPage;
import com.schema.loader.cache.LRUCache;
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
