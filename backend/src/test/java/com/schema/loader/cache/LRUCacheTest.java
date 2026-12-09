package com.schema.loader.cache;

import com.schema.loader.model.Page;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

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

    private LRUCache<String, Page> newPageCache(int capacity) {
        return new LRUCache<>(capacity, Page::getPageName);
    }

    private void assertInvariants(LRUCache<?, ?> cache) {
        assertEquals(cache.getMapSize(), cache.getListSize());
        CacheStats stats = cache.getStats();
        assertEquals(stats.currentSize(), cache.getMapSize());
        assertTrue(stats.currentSize() <= stats.capacity());
    }

    @Test
    void statsWithZeroRequests_returnsZeroHitRatioAndMaxCapacity() {
        LRUCache<String, Page> cache = new LRUCache<>(Page::getPageName);
        CacheStats stats = cache.getStats();

        assertEquals(4, stats.capacity());
        assertEquals(LRUCache.DEFAULT_MAX_CAPACITY, stats.maxCapacity());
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
        LRUCache<String, Page> cache = newPageCache(4);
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
        LRUCache<String, Page> cache = newPageCache(4);
        cache.put("p1", page("p1", "Old Name"));
        cache.put("p2", page("p2", "Doctors"));
        cache.put("p1", page("p1", "Updated Name"));
        cache.put("p1", page("p1", "Updated Name 2"));

        assertEquals(2, cache.getStats().currentSize());
        assertEquals(List.of("p1", "p2"), cache.getPages().stream().map(Page::getPageId).toList());
        assertEquals("Updated Name 2", cache.get("p1").getPageName());
        assertInvariants(cache);
    }

    @Test
    void evictionOrder_evictsLeastRecentlyUsedFirst() {
        LRUCache<String, Page> cache = newPageCache(4);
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
    void evictionLabel_fallsBackToKeyToStringWhenLabelIsNull() {
        UUID key1 = UUID.randomUUID();
        UUID key2 = UUID.randomUUID();
        LRUCache<UUID, String> cache = new LRUCache<>(1, 10, value -> null);

        cache.put(key1, "v1");
        cache.put(key2, "v2");

        assertEquals(key1.toString(), cache.getStats().lastEvictedPage());
    }

    @Test
    void capacityOne_evictsOnEveryNewKey() {
        LRUCache<String, Page> cache = newPageCache(1);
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
    void invalidatePresentAndAbsentKey_doesNotIncrementEvictionsAndBumpsEpoch() {
        LRUCache<String, Page> cache = newPageCache(4);
        cache.put("p1", page("p1", "Patients"));
        cache.put("p2", page("p2", "Doctors"));

        long epoch0 = cache.currentEpoch();
        assertTrue(cache.invalidate("p1"));
        long epoch1 = cache.currentEpoch();
        assertTrue(epoch1 > epoch0);

        assertFalse(cache.invalidate("unknown"));
        long epoch2 = cache.currentEpoch();
        assertTrue(epoch2 > epoch1);

        CacheStats stats = cache.getStats();
        assertEquals(1, stats.currentSize());
        assertEquals(0, stats.evictions());
        assertNull(stats.lastEvictedPage());
        assertNull(cache.get("p1"));
        assertInvariants(cache);
    }

    @Test
    void putIfEpoch_rejectedAfterInvalidateInvalidateAllAndClear_acceptedAfterEvictionAndResize() {
        LRUCache<String, Page> cache = newPageCache(2);
        long initialEpoch = cache.currentEpoch();

        // Accepted when epoch matches
        assertTrue(cache.putIfEpoch("p1", page("p1", "Patients"), initialEpoch));
        assertTrue(cache.putIfEpoch("p2", page("p2", "Doctors"), initialEpoch));

        // Eviction does NOT change epoch -> putIfEpoch with initialEpoch still accepted
        assertTrue(cache.putIfEpoch("p3", page("p3", "Billing"), initialEpoch));
        assertEquals(initialEpoch, cache.currentEpoch());
        assertEquals(1, cache.getStats().evictions());

        // Resize does NOT change epoch -> putIfEpoch with initialEpoch still accepted
        cache.resize(1);
        assertEquals(initialEpoch, cache.currentEpoch());
        assertTrue(cache.putIfEpoch("p4", page("p4", "Labs"), initialEpoch));

        // Invalidate on uncached key bumps epoch -> old epoch rejected
        assertFalse(cache.invalidate("uncached"));
        assertFalse(cache.putIfEpoch("p5", page("p5", "Stale"), initialEpoch));
        assertNull(cache.get("p5"));

        // invalidateAll bumps epoch -> previous epoch rejected
        long afterInvalidate = cache.currentEpoch();
        cache.invalidateAll(List.of("p4", "missing"));
        assertTrue(cache.currentEpoch() > afterInvalidate);
        assertFalse(cache.putIfEpoch("p4", page("p4", "Stale2"), afterInvalidate));
        assertEquals(0, cache.getStats().currentSize());

        // clear bumps epoch -> previous epoch rejected
        long afterInvalidateAll = cache.currentEpoch();
        cache.clear();
        assertTrue(cache.currentEpoch() > afterInvalidateAll);
        assertFalse(cache.putIfEpoch("p6", page("p6", "Stale3"), afterInvalidateAll));
        assertTrue(cache.putIfEpoch("p6", page("p6", "Fresh"), cache.currentEpoch()));
        assertInvariants(cache);
    }

    @Test
    void resizeDown_evictsOldestEntriesFirstAndCountsEvictions() {
        LRUCache<String, Page> cache = newPageCache(4);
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
        LRUCache<String, Page> cache = newPageCache(2);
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
        assertThrows(IllegalArgumentException.class, () -> new LRUCache<String, Page>(0, Page::getPageName));
        assertThrows(IllegalArgumentException.class, () -> new LRUCache<String, Page>(-2, Page::getPageName));
        assertThrows(IllegalArgumentException.class, () -> new LRUCache<String, Page>(101, 100, Page::getPageName));

        LRUCache<String, Page> cache = new LRUCache<>(4, 10, Page::getPageName);
        assertThrows(IllegalArgumentException.class, () -> cache.resize(0));
        assertThrows(IllegalArgumentException.class, () -> cache.resize(-1));
        assertThrows(IllegalArgumentException.class, () -> cache.resize(11));
        assertInvariants(cache);
    }

    @Test
    void hitRatio_isRoundedToTwoDecimals() {
        LRUCache<String, Page> cache = newPageCache(4);
        cache.put("p1", page("p1", "Patients"));
        cache.get("p1");      // hit 1
        cache.get("p1");      // hit 2
        cache.get("missing"); // miss 1 -> 2/3 = 66.67%

        assertEquals(66.67, cache.getStats().hitRatio());
    }

    @Test
    void randomOperations_maintainMapAndListSizeEquality() {
        LRUCache<Integer, String> cache = new LRUCache<>(4, 20, Object::toString);
        ThreadLocalRandom rnd = ThreadLocalRandom.current();

        for (int i = 0; i < 2000; i++) {
            int key = rnd.nextInt(1, 15);
            int op = rnd.nextInt(100);
            if (op < 35) {
                cache.get(key);
            } else if (op < 65) {
                cache.put(key, "val-" + key + "-" + i);
            } else if (op < 80) {
                long epoch = cache.currentEpoch();
                cache.putIfEpoch(key, "epoch-val-" + key, epoch);
            } else if (op < 90) {
                cache.invalidate(key);
            } else if (op < 95) {
                cache.invalidateAll(List.of(key, key + 1));
            } else {
                cache.resize(rnd.nextInt(1, 11));
            }
            assertInvariants(cache);
        }
    }

    @Test
    @Timeout(value = 15, unit = TimeUnit.SECONDS)
    void concurrentStressTest_maintainsMapAndListConsistency() throws Exception {
        LRUCache<String, Page> cache = newPageCache(4);
        int threads = 8;
        int opsPerThread = 5000;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch startGate = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();

        for (int t = 0; t < threads; t++) {
            futures.add(pool.submit(() -> {
                startGate.await();
                ThreadLocalRandom rnd = ThreadLocalRandom.current();
                for (int i = 0; i < opsPerThread; i++) {
                    String key = "p" + rnd.nextInt(1, 15);
                    int op = rnd.nextInt(100);
                    if (op < 40) {
                        cache.get(key);
                    } else if (op < 65) {
                        cache.put(key, page(key, "Page " + key));
                    } else if (op < 80) {
                        long epoch = cache.currentEpoch();
                        cache.putIfEpoch(key, page(key, "Page " + key), epoch);
                    } else if (op < 90) {
                        cache.invalidate(key);
                    } else if (op < 94) {
                        cache.invalidateAll(List.of(key, "p" + rnd.nextInt(1, 15)));
                    } else if (op < 98) {
                        cache.resize(rnd.nextInt(1, 9));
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
            f.get(15, TimeUnit.SECONDS);
        }
        pool.shutdown();
        assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS));

        assertInvariants(cache);
    }
}
