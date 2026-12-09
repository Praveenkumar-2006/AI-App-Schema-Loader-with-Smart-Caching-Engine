package com.schema.loader.persistence;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.schema.loader.ai.AIProvider;
import com.schema.loader.ai.AIProviderManager;
import com.schema.loader.exception.AIProviderException;
import com.schema.loader.persistence.entity.PageSchemaEntity;
import com.schema.loader.persistence.repository.ApplicationRepository;
import com.schema.loader.persistence.repository.PageSchemaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.storage.delay-ms=0")
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class BlueprintGenerationIntegrationTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Container
    static final PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:16")
                    .withDatabaseName("schema_loader_gen_test")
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

    @MockitoBean
    private AIProviderManager aiProviderManager;

    @Autowired
    private ApplicationRepository applicationRepository;

    @MockitoSpyBean
    private PageSchemaRepository pageSchemaRepository;

    private AIProvider mockProvider;

    @BeforeEach
    void setUp() {
        reset(pageSchemaRepository);
        applicationRepository.deleteAll();
        mockProvider = mock(AIProvider.class);
        when(aiProviderManager.getActiveProvider()).thenReturn(mockProvider);
    }

    @Test
    void generateApplication_happyPathStoresAppAndTenPagesWithNoTransactionDuringAiCall() throws Exception {
        AtomicBoolean txActiveDuringAi = new AtomicBoolean(true);
        String validJson = buildBlueprintJson(10, false);

        when(mockProvider.generateBlueprint(anyString())).thenAnswer(inv -> {
            txActiveDuringAi.set(TransactionSynchronizationManager.isActualTransactionActive());
            return validJson;
        });

        mockMvc.perform(post("/api/applications/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Clinic Suite\",\"description\":\"Manage patients and doctors\",\"category\":\"Healthcare\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.application.name").value("Clinic Suite"))
                .andExpect(jsonPath("$.application.pageCount").value(10))
                .andExpect(jsonPath("$.pages.length()").value(10))
                .andExpect(jsonPath("$.pages[0].pageOrder").value(0))
                .andExpect(jsonPath("$.pages[9].pageOrder").value(9))
                .andExpect(content().string(not(containsString("schemaJson"))));

        assertFalse(txActiveDuringAi.get(), "No DB transaction may be active during AI call");
        assertEquals(1L, applicationRepository.count());
        assertEquals(10L, pageSchemaRepository.count());

        UUID appId = applicationRepository.findAll().get(0).getId();
        List<PageSchemaEntity> pages = pageSchemaRepository.findAll().stream()
                .filter(p -> p.getApplication().getId().equals(appId))
                .sorted((a, b) -> Integer.compare(a.getPageOrder(), b.getPageOrder()))
                .toList();
        assertEquals(10, pages.size());
        for (int i = 0; i < 10; i++) {
            assertEquals(i, pages.get(i).getPageOrder());
            assertEquals("legacy_page_" + (i + 1), pages.get(i).getSchemaJson().get("pageKey").asText());
            assertTrue(pages.get(i).getSchemaJson().get("fields").isArray());
            assertTrue(pages.get(i).getSchemaJson().get("records").isArray());
        }
    }

    @Test
    void generateApplication_nineOrElevenPagesReturns422AndStoresNothing() throws Exception {
        when(mockProvider.generateBlueprint(anyString())).thenReturn(buildBlueprintJson(9, false));
        mockMvc.perform(post("/api/applications/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Nine Pages\",\"description\":\"prompt\"}"))
                .andExpect(status().isUnprocessableEntity());

        when(mockProvider.generateBlueprint(anyString())).thenReturn(buildBlueprintJson(11, false));
        mockMvc.perform(post("/api/applications/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Eleven Pages\",\"description\":\"prompt\"}"))
                .andExpect(status().isUnprocessableEntity());

        assertEquals(0L, applicationRepository.count());
        assertEquals(0L, pageSchemaRepository.count());
    }

    @Test
    void generateApplication_duplicatePageNamesReturns422AndStoresNothing() throws Exception {
        when(mockProvider.generateBlueprint(anyString())).thenReturn(buildBlueprintJson(10, true));

        mockMvc.perform(post("/api/applications/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Dup Page App\",\"description\":\"prompt\"}"))
                .andExpect(status().isUnprocessableEntity());

        assertEquals(0L, applicationRepository.count());
        assertEquals(0L, pageSchemaRepository.count());
    }

    @Test
    void generateApplication_geminiExceptionReturns502AndStoresNothing() throws Exception {
        when(mockProvider.generateBlueprint(anyString()))
                .thenThrow(new AIProviderException("Gemini upstream error", HttpStatus.BAD_GATEWAY));

        mockMvc.perform(post("/api/applications/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Failed AI App\",\"description\":\"prompt\"}"))
                .andExpect(status().isBadGateway());

        assertEquals(0L, applicationRepository.count());
        assertEquals(0L, pageSchemaRepository.count());
    }

    @Test
    void generateApplication_dbFailureOnSeventhPageRollsBackEverything() throws Exception {
        when(mockProvider.generateBlueprint(anyString())).thenReturn(buildBlueprintJson(10, false));

        AtomicInteger saveCount = new AtomicInteger(0);
        doAnswer(inv -> {
            if (saveCount.incrementAndGet() == 7) {
                throw new RuntimeException("Simulated DB failure on 7th page");
            }
            return inv.callRealMethod();
        }).when(pageSchemaRepository).saveAndFlush(any(PageSchemaEntity.class));

        mockMvc.perform(post("/api/applications/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Rollback Gen App\",\"description\":\"prompt\"}"))
                .andExpect(status().isInternalServerError());

        assertEquals(0L, applicationRepository.count());
        assertEquals(0L, pageSchemaRepository.count());
    }

    @Test
    void generateApplication_duplicateAppNameReturns409WithoutCallingAi() throws Exception {
        when(mockProvider.generateBlueprint(anyString())).thenReturn(buildBlueprintJson(10, false));
        mockMvc.perform(post("/api/applications/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Unique App\",\"description\":\"prompt\"}"))
                .andExpect(status().isCreated());

        reset(mockProvider);

        mockMvc.perform(post("/api/applications/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"unique app\",\"description\":\"prompt\"}"))
                .andExpect(status().isConflict());

        verifyNoInteractions(mockProvider);
        assertEquals(1L, applicationRepository.count());
    }

    private String buildBlueprintJson(int pageCount, boolean duplicatePageNames) throws Exception {
        List<Map<String, Object>> pages = new ArrayList<>();
        for (int i = 1; i <= pageCount; i++) {
            String pageName = (duplicatePageNames && i == 2) ? "page 1" : "Page " + i;
            pages.add(Map.of(
                    "pageId", "legacy_page_" + i,
                    "pageName", pageName,
                    "fields", List.of(
                            Map.of("fieldName", "id", "label", "ID", "type", "number", "required", true),
                            Map.of("fieldName", "title", "label", "Title", "type", "text", "required", true)
                    ),
                    "records", List.of(
                            Map.of("id", i, "title", "Item " + i)
                    )
            ));
        }
        return OBJECT_MAPPER.writeValueAsString(Map.of(
                "appName", "Generated App",
                "description", "Generated description",
                "pages", pages
        ));
    }
}
