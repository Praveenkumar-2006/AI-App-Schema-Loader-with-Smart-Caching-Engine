package com.schema.loader.cache;

import com.schema.loader.model.Page;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LRUCacheTest {

    private Page page(String id, String name) {
        return new Page(id, name, List.of(), List.of());
    }

    private void assertInvariants(LRUCache cache) {
        assertEquals(cache.getMapSize(), cache.getListSize());
        CacheStats stats = cache.getStats();
        assertEquals(stats.currentSize(), cache.getMapSize());
        assertTrue(stats.currentSize() <= stats.capacity());
    }

    @Test
    void statsWithZeroRequests_returnsZeroHitRatio() {
        LRUCache cache = new LRUCache();
        CacheStats stats = cache.getStats();

        assertEquals(4, stats.capacity());
        assertEquals(0, stats.currentSize());
        assertEquals(0, stats.hits());
        assertEquals(0, stats.misses());
        assertEquals(0, stats.totalRequests());
        assertEquals(0.0, stats.hitRatio());
        assertEquals(0, stats.evictions());
        assertNull(stats.lastEvictedPage());
    }

    @Test
    void getHitAndMiss_updatesCountersAndOrder() {
        LRUCache cache = new LRUCache(4);
        assertNull(cache.get("missing"));

        cache.put("p1", page("p1", "Patients"));
        cache.put("p2", page("p2", "Doctors"));

        Page hit = cache.get("p1");
        assertNotNull(hit);
        assertEquals("Patients", hit.getPageName());

        List<String> order = cache.getPages().stream().map(Page::getPageId).toList();
        assertEquals(List.of("p1", "p2"), order);

        CacheStats stats = cache.getStats();
        assertEquals(1, stats.hits());
        assertEquals(1, stats.misses());
        assertEquals(2, stats.totalRequests());
        assertEquals(50.0, stats.hitRatio());
        assertInvariants(cache);
    }

    @Test
    void putExistingKey_updatesValueAndMovesToMruWithoutDuplicate() {
        LRUCache cache = new LRUCache(4);
        cache.put("p1", page("p1", "Old Name"));
        cache.put("p2", page("p2", "Doctors"));
        cache.put("p1", page("p1", "Updated Name"));

        assertEquals(2, cache.getStats().currentSize());
        assertEquals(List.of("p1", "p2"), cache.getPages().stream().map(Page::getPageId).toList());
        assertEquals("Updated Name", cache.get("p1").getPageName());
        assertInvariants(cache);
    }

    @Test
    void evictionOrder_evictsLeastRecentlyUsedFirst() {
        LRUCache cache = new LRUCache(4);
        cache.put("p1", page("p1", "Patients"));
        cache.put("p2", page("p2", "Doctors"));
        cache.put("p3", page("p3", "Appointments"));
        cache.put("p4", page("p4", "Billing"));

        // Access p1 so p2 becomes LRU
        assertNotNull(cache.get("p1"));

        // Insert p5 -> evicts p2 ("Doctors")
        cache.put("p5", page("p5", "Departments"));

        assertNull(cache.get("p2"));
        assertEquals(List.of("p5", "p1", "p4", "p3"), cache.getPages().stream().map(Page::getPageId).toList());
        CacheStats stats = cache.getStats();
        assertEquals(1, stats.evictions());
        assertEquals("Doctors", stats.lastEvictedPage());
        assertInvariants(cache);
    }

    @Test
    void capacityOne_evictsOnEveryNewKey() {
        LRUCache cache = new LRUCache(1);
        cache.put("p1", page("p1", "Patients"));
        cache.put("p2", page("p2", "Doctors"));

        assertEquals(1, cache.getStats().currentSize());
        assertNull(cache.get("p1"));
        assertNotNull(cache.get("p2"));
        assertEquals(1, cache.getStats().evictions());
        assertEquals("Patients", cache.getStats().lastEvictedPage());
        assertInvariants(cache);
    }

    @Test
    void invalidatePresentAndAbsentKey_doesNotIncrementEvictions() {
        LRUCache cache = new LRUCache(4);
        cache.put("p1", page("p1", "Patients"));
        cache.put("p2", page("p2", "Doctors"));

        assertTrue(cache.invalidate("p1"));
        assertFalse(cache.invalidate("unknown"));

        CacheStats stats = cache.getStats();
        assertEquals(1, stats.currentSize());
        assertEquals(0, stats.evictions());
        assertNull(stats.lastEvictedPage());
        assertNull(cache.get("p1"));
        assertInvariants(cache);
    }

    @Test
    void resizeDown_evictsOldestEntriesFirstAndCountsEvictions() {
        LRUCache cache = new LRUCache(4);
        cache.put("p1", page("p1", "Patients"));
        cache.put("p2", page("p2", "Doctors"));
        cache.put("p3", page("p3", "Appointments"));
        cache.put("p4", page("p4", "Billing"));
        // Order MRU -> LRU: p4, p3, p2, p1

        CacheStats after = cache.resize(2);

        assertEquals(2, after.capacity());
        assertEquals(2, after.currentSize());
        assertEquals(2, after.evictions());
        assertEquals("Doctors", after.lastEvictedPage());
        assertEquals(List.of("p4", "p3"), cache.getPages().stream().map(Page::getPageId).toList());
        assertInvariants(cache);
    }

    @Test
    void resizeUp_preservesExistingEntries() {
        LRUCache cache = new LRUCache(2);
        cache.put("p1", page("p1", "Patients"));
        cache.put("p2", page("p2", "Doctors"));

        CacheStats after = cache.resize(5);

        assertEquals(5, after.capacity());
        assertEquals(2, after.currentSize());
        assertEquals(0, after.evictions());
        assertInvariants(cache);
    }

    @Test
    void invalidCapacity_isRejected() {
        assertThrows(IllegalArgumentException.class, () -> new LRUCache(0));
        assertThrows(IllegalArgumentException.class, () -> new LRUCache(-2));
        assertThrows(IllegalArgumentException.class, () -> new LRUCache(101, 100));

        LRUCache cache = new LRUCache(4, 10);
        assertThrows(IllegalArgumentException.class, () -> cache.resize(0));
        assertThrows(IllegalArgumentException.class, () -> cache.resize(-1));
        assertThrows(IllegalArgumentException.class, () -> cache.resize(11));
        assertInvariants(cache);
    }

    @Test
    void hitRatio_isRoundedToTwoDecimals() {
        LRUCache cache = new LRUCache(4);
        cache.put("p1", page("p1", "Patients"));
        cache.get("p1");      // hit 1
        cache.get("p1");      // hit 2
        cache.get("missing"); // miss 1 -> 2/3 = 66.67%

        assertEquals(66.67, cache.getStats().hitRatio());
    }

    @Test
    void concurrentAccess_maintainsMapAndListConsistency() throws Exception {
        LRUCache cache = new LRUCache(4);
        int threads = 12;
        int opsPerThread = 200;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch startGate = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();

        for (int t = 0; t < threads; t++) {
            futures.add(pool.submit(() -> {
                startGate.await();
                ThreadLocalRandom rnd = ThreadLocalRandom.current();
                for (int i = 0; i < opsPerThread; i++) {
                    String key = "p" + rnd.nextInt(1, 11);
                    int op = rnd.nextInt(100);
                    if (op < 45) {
                        cache.get(key);
                    } else if (op < 80) {
                        cache.put(key, page(key, "Page " + key));
                    } else if (op < 92) {
                        cache.invalidate(key);
                    } else if (op < 96) {
                        cache.resize(rnd.nextInt(2, 7));
                    } else {
                        cache.getPages();
                        cache.getStats();
                    }
                }
                return null;
            }));
        }

        startGate.countDown();
        for (Future<?> f : futures) {
            f.get();
        }
        pool.shutdown();

        assertInvariants(cache);
    }
}
