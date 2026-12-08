package com.schema.loader.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.schema.loader.exception.PageNotFoundException;
import com.schema.loader.exception.StorageException;
import com.schema.loader.model.Blueprint;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

@Service
public class StorageService {

    private final ObjectMapper objectMapper;
    private final Path blueprintPath;
    private final long delayMs;
    private final Object fileLock = new Object();

    public StorageService(ObjectMapper objectMapper, String blueprintPath) {
        this(objectMapper, blueprintPath, 1000L);
    }

    @Autowired
    public StorageService(
            ObjectMapper objectMapper,
            @Value("${app.storage.blueprint-path:data/blueprint.json}") String blueprintPath,
            @Value("${app.storage.delay-ms:1000}") long delayMs) {
        this.objectMapper = objectMapper;
        this.blueprintPath = Paths.get(blueprintPath);
        this.delayMs = Math.max(0L, delayMs);
    }

    public void saveBlueprint(Blueprint blueprint) {
        synchronized (fileLock) {
            try {
                Path parent = blueprintPath.toAbsolutePath().getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Path tempFile = Files.createTempFile(parent, "blueprint-", ".tmp");
                try {
                    objectMapper.writeValue(tempFile.toFile(), blueprint);
                    Files.move(tempFile, blueprintPath.toAbsolutePath(),
                            StandardCopyOption.REPLACE_EXISTING,
                            StandardCopyOption.ATOMIC_MOVE);
                } catch (IOException moveEx) {
                    Files.move(tempFile, blueprintPath.toAbsolutePath(), StandardCopyOption.REPLACE_EXISTING);
                } finally {
                    Files.deleteIfExists(tempFile);
                }
            } catch (IOException ex) {
                throw new StorageException("Failed to save blueprint to " + blueprintPath, ex);
            }
        }
    }

    public Blueprint loadBlueprintRaw() {
        synchronized (fileLock) {
            Path absolute = blueprintPath.toAbsolutePath();
            if (!Files.exists(absolute)) {
                return null;
            }
            try {
                return objectMapper.readValue(absolute.toFile(), Blueprint.class);
            } catch (IOException ex) {
                throw new StorageException("Failed to read blueprint from " + blueprintPath, ex);
            }
        }
    }

    public Blueprint loadBlueprintOrThrow() {
        Blueprint blueprint = loadBlueprintRaw();
        if (blueprint == null) {
            throw new PageNotFoundException("No blueprint has been generated yet");
        }
        return blueprint;
    }

    /**
     * Simulates slow storage by applying the configured delay once per actual storage read.
     */
    public Blueprint readBlueprintWithDelay() {
        applyReadDelay();
        return loadBlueprintOrThrow();
    }

    private void applyReadDelay() {
        if (delayMs <= 0) {
            return;
        }
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new StorageException("Interrupted during simulated storage read delay", ex);
        }
    }

    public Path getBlueprintPath() {
        return blueprintPath;
    }

    public long getDelayMs() {
        return delayMs;
    }
}
