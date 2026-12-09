package com.schema.loader.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.schema.loader.dto.GenerateApplicationResponse;
import com.schema.loader.dto.PageSchemaSummaryResponse;
import com.schema.loader.model.Blueprint;
import com.schema.loader.persistence.entity.PageSchemaEntity;
import com.schema.loader.persistence.repository.ApplicationRepository;
import com.schema.loader.persistence.repository.PageSchemaRepository;
import com.schema.loader.service.BlueprintPersistenceService.PreparedPage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Stream;

@Component
@Profile("migrate-json")
public class BlueprintJsonImporter implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BlueprintJsonImporter.class);
    private static final DateTimeFormatter BACKUP_TS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final Path blueprintPath;
    private final ObjectMapper objectMapper;
    private final BlueprintMapper blueprintMapper;
    private final ApplicationRepository applicationRepository;
    private final PageSchemaRepository pageSchemaRepository;
    private final BlueprintPersistenceService blueprintPersistenceService;

    public BlueprintJsonImporter(
            @Value("${app.storage.blueprint-path:data/blueprint.json}") String blueprintPath,
            ObjectMapper objectMapper,
            BlueprintMapper blueprintMapper,
            ApplicationRepository applicationRepository,
            PageSchemaRepository pageSchemaRepository,
            BlueprintPersistenceService blueprintPersistenceService) {
        this.blueprintPath = Paths.get(blueprintPath);
        this.objectMapper = objectMapper;
        this.blueprintMapper = blueprintMapper;
        this.applicationRepository = applicationRepository;
        this.pageSchemaRepository = pageSchemaRepository;
        this.blueprintPersistenceService = blueprintPersistenceService;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        importBlueprint();
    }

    public GenerateApplicationResponse importBlueprint() throws IOException {
        Path absolute = blueprintPath.toAbsolutePath();
        if (!Files.exists(absolute)) {
            throw new IllegalStateException("Blueprint file does not exist: " + absolute);
        }

        ensureBackupExists(absolute);

        String rawJson = Files.readString(absolute);
        JsonNode root = objectMapper.readTree(rawJson);
        String category = (root != null && root.has("category") && root.get("category").isTextual()
                && !root.get("category").asText().isBlank())
                ? root.get("category").asText().trim()
                : null;

        Blueprint blueprint = blueprintMapper.parseAndValidate(rawJson);
        List<PreparedPage> preparedPages = blueprintMapper.validateAndPreparePages(blueprint.getPages());

        String trimmedAppName = blueprint.getAppName().trim();
        if (applicationRepository.existsByNameIgnoreCase(trimmedAppName)) {
            log.info("Skipping JSON import: application '{}' already exists in PostgreSQL", trimmedAppName);
            return null;
        }

        GenerateApplicationResponse response = blueprintPersistenceService.saveApplicationWithPages(
                trimmedAppName,
                blueprint.getDescription(),
                category,
                preparedPages
        );

        verifyStoredContent(preparedPages, response.pages());
        logMappingTable(preparedPages, response.pages());
        return response;
    }

    private void ensureBackupExists(Path sourceFile) throws IOException {
        Path parent = sourceFile.getParent();
        if (parent == null) {
            return;
        }
        String prefix = sourceFile.getFileName().toString() + ".bak-";
        boolean hasBackup;
        try (Stream<Path> entries = Files.list(parent)) {
            hasBackup = entries.anyMatch(p -> p.getFileName().toString().startsWith(prefix));
        }
        if (!hasBackup) {
            Path backupFile = parent.resolve(prefix + LocalDateTime.now().format(BACKUP_TS));
            Files.copy(sourceFile, backupFile);
            log.info("Created blueprint backup at {}", backupFile);
        }
    }

    private void verifyStoredContent(
            List<PreparedPage> preparedPages,
            List<PageSchemaSummaryResponse> savedSummaries) {
        for (int i = 0; i < preparedPages.size(); i++) {
            PreparedPage expected = preparedPages.get(i);
            PageSchemaSummaryResponse summary = savedSummaries.get(i);
            PageSchemaEntity stored = pageSchemaRepository.findById(summary.id())
                    .orElseThrow(() -> new IllegalStateException("Missing stored page: " + summary.id()));

            if (!BlueprintMapper.jsonTreesEqual(expected.schemaJson(), stored.getSchemaJson())) {
                throw new IllegalStateException(
                        "Stored schema_json mismatch for page '" + expected.pageName() + "' (" + summary.id() + ")");
            }
        }
    }

    private void logMappingTable(
            List<PreparedPage> preparedPages,
            List<PageSchemaSummaryResponse> savedSummaries) {
        StringBuilder sb = new StringBuilder("Imported blueprint page mapping (legacy pageKey -> UUID):\n");
        for (int i = 0; i < preparedPages.size(); i++) {
            String legacyKey = preparedPages.get(i).schemaJson().get("pageKey").asText();
            PageSchemaSummaryResponse summary = savedSummaries.get(i);
            sb.append(String.format("  [%d] %-16s -> %s (%s)%n",
                    summary.pageOrder(), legacyKey, summary.id(), summary.pageName()));
        }
        log.info(sb.toString());
    }
}
