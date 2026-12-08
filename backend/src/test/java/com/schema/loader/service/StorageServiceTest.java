package com.schema.loader.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.schema.loader.exception.PageNotFoundException;
import com.schema.loader.model.Blueprint;
import com.schema.loader.model.FieldDefinition;
import com.schema.loader.model.Page;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StorageServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void loadBlueprintRaw_whenMissing_returnsNull(@TempDir Path tempDir) {
        StorageService storage = new StorageService(objectMapper, tempDir.resolve("missing.json").toString(), 0L);
        assertNull(storage.loadBlueprintRaw());
    }

    @Test
    void loadBlueprintOrThrow_whenMissing_throwsPageNotFound(@TempDir Path tempDir) {
        StorageService storage = new StorageService(objectMapper, tempDir.resolve("missing.json").toString(), 0L);
        assertThrows(PageNotFoundException.class, storage::loadBlueprintOrThrow);
    }

    @Test
    void saveAndReadBlueprintWithDelay_appliesConfiguredDelay(@TempDir Path tempDir) {
        Path file = tempDir.resolve("blueprint.json");
        StorageService storage = new StorageService(objectMapper, file.toString(), 150L);

        Blueprint blueprint = new Blueprint(
                "Test App",
                "Test Description",
                List.of(new Page(
                        "patients",
                        "Patients",
                        List.of(new FieldDefinition("name", "Name", "text", true)),
                        List.of(Map.of("name", "Alice"))
                ))
        );
        storage.saveBlueprint(blueprint);

        long startNs = System.nanoTime();
        Blueprint loaded = storage.readBlueprintWithDelay();
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;

        assertNotNull(loaded);
        assertEquals("Test App", loaded.getAppName());
        assertTrue(elapsedMs >= 130L, "Expected delay >= 130ms, got " + elapsedMs + "ms");
    }
}
