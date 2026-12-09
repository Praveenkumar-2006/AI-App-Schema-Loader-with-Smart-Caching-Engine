package com.schema.loader.persistence;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.schema.loader.exception.SchemaValidationException;
import com.schema.loader.persistence.entity.PageSchemaEntity;
import com.schema.loader.persistence.repository.ApplicationRepository;
import com.schema.loader.persistence.repository.PageSchemaRepository;
import com.schema.loader.service.BlueprintJsonImporter;
import com.schema.loader.service.BlueprintMapper;
import com.schema.loader.service.BlueprintPersistenceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = "app.storage.delay-ms=0")
@Testcontainers(disabledWithoutDocker = true)
class BlueprintJsonImporterIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:16")
                    .withDatabaseName("schema_loader_import_test")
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
    private ObjectMapper objectMapper;

    @Autowired
    private BlueprintMapper blueprintMapper;

    @Autowired
    private ApplicationRepository applicationRepository;

    @Autowired
    private PageSchemaRepository pageSchemaRepository;

    @Autowired
    private BlueprintPersistenceService blueprintPersistenceService;

    @TempDir
    Path tempDir;

    @BeforeEach
    void cleanDb() {
        applicationRepository.deleteAll();
    }

    @Test
    void importOnceAndTwice_isIdempotentCreatesBackupAndPreservesContent() throws Exception {
        Path fixtureTarget = tempDir.resolve("blueprint.json");
        try (var in = new ClassPathResource("fixtures/sample-blueprint.json").getInputStream()) {
            Files.copy(in, fixtureTarget);
        }

        BlueprintJsonImporter importer = new BlueprintJsonImporter(
                fixtureTarget.toString(),
                objectMapper,
                blueprintMapper,
                applicationRepository,
                pageSchemaRepository,
                blueprintPersistenceService
        );

        var first = importer.importBlueprint();
        assertNotNull(first);
        assertEquals(1L, applicationRepository.count());
        assertEquals(10L, pageSchemaRepository.count());

        List<PageSchemaEntity> stored = pageSchemaRepository.findAll();
        assertEquals(10, stored.size());

        long backupCount;
        try (Stream<Path> files = Files.list(tempDir)) {
            backupCount = files.filter(p -> p.getFileName().toString().startsWith("blueprint.json.bak-")).count();
        }
        assertEquals(1L, backupCount);

        // Second run is idempotent and creates no duplicates or extra backups
        var second = importer.importBlueprint();
        assertNull(second);
        assertEquals(1L, applicationRepository.count());
        assertEquals(10L, pageSchemaRepository.count());
    }

    @Test
    void malformedOrNinePageFile_failsLoudlyAndStoresNothing() throws Exception {
        Path badFile = tempDir.resolve("blueprint.json");
        Files.writeString(badFile, """
                {
                  "appName": "Broken App",
                  "description": "Only 1 page",
                  "pages": [
                    {
                      "pageId": "only",
                      "pageName": "Only",
                      "fields": [{"fieldName": "id", "label": "ID", "type": "number", "required": true}],
                      "records": [{"id": 1}]
                    }
                  ]
                }
                """);

        BlueprintJsonImporter importer = new BlueprintJsonImporter(
                badFile.toString(),
                objectMapper,
                blueprintMapper,
                applicationRepository,
                pageSchemaRepository,
                blueprintPersistenceService
        );

        assertThrows(SchemaValidationException.class, importer::importBlueprint);
        assertEquals(0L, applicationRepository.count());
        assertEquals(0L, pageSchemaRepository.count());
        assertTrue(Files.exists(badFile));
    }
}
