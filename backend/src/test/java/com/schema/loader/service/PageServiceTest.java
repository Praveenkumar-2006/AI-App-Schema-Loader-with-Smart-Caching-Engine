package com.schema.loader.service;

import com.schema.loader.cache.LRUCache;
import com.schema.loader.dto.UpdatePageRequest;
import com.schema.loader.exception.PageNotFoundException;
import com.schema.loader.exception.StorageException;
import com.schema.loader.model.Blueprint;
import com.schema.loader.model.FieldDefinition;
import com.schema.loader.model.Page;
import com.schema.loader.validation.PageValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PageServiceTest {

    @Mock
    private StorageService storageService;

    private LRUCache<String, Page> lruCache;
    private PageService pageService;

    @BeforeEach
    void setUp() {
        lruCache = new LRUCache<>(4, Page::getPageName);
        pageService = new PageService(storageService, lruCache, new PageValidator());
    }

    private Blueprint sampleBlueprint() {
        Page patients = new Page(
                "patients",
                "Patients",
                List.of(new FieldDefinition("name", "Name", "text", true)),
                List.of(Map.of("name", "Alice"))
        );
        Page doctors = new Page(
                "doctors",
                "Doctors",
                List.of(new FieldDefinition("name", "Name", "text", true)),
                List.of(Map.of("name", "Dr. Bob"))
        );
        return new Blueprint("Hospital", "Desc", List.of(patients, doctors));
    }

    @Test
    void getPageById_missReadsStorageOnce_thenHitSkipsStorage() {
        when(storageService.readBlueprintWithDelay()).thenReturn(sampleBlueprint());

        Page first = pageService.getPageById("patients");
        Page second = pageService.getPageById("patients");

        assertEquals("Patients", first.getPageName());
        assertEquals("Patients", second.getPageName());
        verify(storageService, times(1)).readBlueprintWithDelay();
        assertEquals(1, lruCache.getStats().misses());
        assertEquals(1, lruCache.getStats().hits());
    }

    @Test
    void getPageById_unknownId_throws404AndIsNotCached() {
        when(storageService.readBlueprintWithDelay()).thenReturn(sampleBlueprint());

        assertThrows(PageNotFoundException.class, () -> pageService.getPageById("unknown"));
        assertEquals(0, lruCache.getStats().currentSize());
        assertNull(lruCache.get("unknown"));
    }

    @Test
    void updatePage_persistsFirstThenInvalidatesWithoutEvictionCount() {
        Blueprint bp = sampleBlueprint();
        when(storageService.readBlueprintWithDelay()).thenReturn(bp);
        when(storageService.loadBlueprintOrThrow()).thenReturn(bp);

        // Cache "patients" first
        pageService.getPageById("patients");
        assertEquals(1, lruCache.getStats().currentSize());

        UpdatePageRequest req = new UpdatePageRequest(
                "Patients Directory",
                List.of(new FieldDefinition("name", "Full Name", "text", true)),
                null
        );

        Page updated = pageService.updatePage("patients", req);

        assertEquals("Patients Directory", updated.getPageName());
        verify(storageService, times(1)).saveBlueprint(any(Blueprint.class));
        assertEquals(0, lruCache.getStats().currentSize());
        assertEquals(0, lruCache.getStats().evictions());

        // Next fetch is a cache miss and loads updated page
        Page reloaded = pageService.getPageById("patients");
        assertEquals("Patients Directory", reloaded.getPageName());
        verify(storageService, times(2)).readBlueprintWithDelay();
    }

    @Test
    void updatePage_whenSaveFails_leavesCacheEntryIntact() {
        Blueprint bp = sampleBlueprint();
        when(storageService.readBlueprintWithDelay()).thenReturn(bp);
        when(storageService.loadBlueprintOrThrow()).thenReturn(bp);
        doThrow(new StorageException("Disk full")).when(storageService).saveBlueprint(any(Blueprint.class));

        pageService.getPageById("patients");
        assertEquals(1, lruCache.getStats().currentSize());

        UpdatePageRequest req = new UpdatePageRequest(
                "New Name",
                List.of(new FieldDefinition("name", "Name", "text", true)),
                null
        );

        assertThrows(StorageException.class, () -> pageService.updatePage("patients", req));

        // Cache still has old entry intact and hit works without storage read
        assertEquals(1, lruCache.getStats().currentSize());
        Page cached = pageService.getPageById("patients");
        assertEquals("Patients", cached.getPageName());
        verify(storageService, times(1)).readBlueprintWithDelay();
    }

    @Test
    void updatePage_uncachedPage_succeedsAndPersists() {
        Blueprint bp = sampleBlueprint();
        when(storageService.loadBlueprintOrThrow()).thenReturn(bp);

        UpdatePageRequest req = new UpdatePageRequest(
                "Doctors Roster",
                List.of(new FieldDefinition("name", "Doctor Name", "text", true)),
                null
        );

        Page updated = pageService.updatePage("doctors", req);

        assertNotNull(updated);
        assertEquals("Doctors Roster", updated.getPageName());
        verify(storageService, times(1)).saveBlueprint(any(Blueprint.class));
        verify(storageService, never()).readBlueprintWithDelay();
        assertEquals(0, lruCache.getStats().currentSize());
    }
}
