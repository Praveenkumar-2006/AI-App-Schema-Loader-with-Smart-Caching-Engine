package com.schema.loader.cache;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;

/**
 * Thread-safe custom LRU cache backed by HashMap + DoublyLinkedList.
 */
public class LRUCache<K, V> {

    public static final int DEFAULT_CAPACITY = 4;
    public static final int DEFAULT_MAX_CAPACITY = 100;

    private final Map<K, CacheNode<K, V>> map;
    private final DoublyLinkedList<K, V> list;
    private final ReentrantLock lock;
    private final int maxCapacity;
    private final Function<V, String> labelOf;

    private int capacity;
    private long hits;
    private long misses;
    private long evictions;
    private long invalidationEpoch;
    private String lastEvictedPage;

    public LRUCache() {
        this(DEFAULT_CAPACITY, DEFAULT_MAX_CAPACITY, null);
    }

    public LRUCache(int initialCapacity) {
        this(initialCapacity, DEFAULT_MAX_CAPACITY, null);
    }

    public LRUCache(int initialCapacity, int maxCapacity) {
        this(initialCapacity, maxCapacity, null);
    }

    public LRUCache(Function<V, String> labelOf) {
        this(DEFAULT_CAPACITY, DEFAULT_MAX_CAPACITY, labelOf);
    }

    public LRUCache(int initialCapacity, Function<V, String> labelOf) {
        this(initialCapacity, DEFAULT_MAX_CAPACITY, labelOf);
    }

    public LRUCache(int initialCapacity, int maxCapacity, Function<V, String> labelOf) {
        if (maxCapacity < 1) {
            throw new IllegalArgumentException("maxCapacity must be >= 1");
        }
        validateCapacity(initialCapacity, maxCapacity);
        this.maxCapacity = maxCapacity;
        this.capacity = initialCapacity;
        this.labelOf = labelOf;
        this.map = new HashMap<>();
        this.list = new DoublyLinkedList<>();
        this.lock = new ReentrantLock();
    }

    public V get(K key) {
        if (key == null) {
            return null;
        }
        lock.lock();
        try {
            CacheNode<K, V> node = map.get(key);
            if (node == null) {
                misses++;
                return null;
            }
            hits++;
            list.moveToFirst(node);
            return node.value;
        } finally {
            lock.unlock();
        }
    }

    public void put(K key, V value) {
        if (key == null || value == null) {
            return;
        }
        lock.lock();
        try {
            putLocked(key, value);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Inserts the entry only if the cache invalidation epoch still matches expectedEpoch.
     * Prevents an in-flight miss from writing stale data after a concurrent invalidation or clear.
     */
    public boolean putIfEpoch(K key, V value, long expectedEpoch) {
        if (key == null || value == null) {
            return false;
        }
        lock.lock();
        try {
            if (invalidationEpoch != expectedEpoch) {
                return false;
            }
            putLocked(key, value);
            return true;
        } finally {
            lock.unlock();
        }
    }

    public long currentEpoch() {
        lock.lock();
        try {
            return invalidationEpoch;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Always increments the invalidation epoch (even if the key is not currently cached)
     * and removes the entry if present. Intentional invalidation does NOT count as an eviction.
     */
    public boolean invalidate(K key) {
        if (key == null) {
            return false;
        }
        lock.lock();
        try {
            invalidationEpoch++;
            CacheNode<K, V> existing = map.remove(key);
            if (existing == null) {
                return false;
            }
            list.remove(existing);
            return true;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Increments the invalidation epoch once under a single lock acquisition and removes
     * every cached key in the given collection.
     */
    public void invalidateAll(Collection<K> keys) {
        if (keys == null) {
            return;
        }
        lock.lock();
        try {
            invalidationEpoch++;
            for (K key : keys) {
                if (key == null) {
                    continue;
                }
                CacheNode<K, V> existing = map.remove(key);
                if (existing != null) {
                    list.remove(existing);
                }
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * Validates and sets new capacity, then evicts LRU entries until size <= capacity.
     * Does not change the invalidation epoch.
     */
    public CacheStats resize(int newCapacity) {
        lock.lock();
        try {
            validateCapacity(newCapacity, maxCapacity);
            this.capacity = newCapacity;
            while (map.size() > capacity) {
                evictLruLocked();
            }
            return buildStatsLocked();
        } finally {
            lock.unlock();
        }
    }

    public List<V> getPages() {
        lock.lock();
        try {
            return list.toList();
        } finally {
            lock.unlock();
        }
    }

    public CacheStats getStats() {
        lock.lock();
        try {
            return buildStatsLocked();
        } finally {
            lock.unlock();
        }
    }

    public void clear() {
        lock.lock();
        try {
            invalidationEpoch++;
            map.clear();
            list.clear();
        } finally {
            lock.unlock();
        }
    }

    int getMapSize() {
        lock.lock();
        try {
            return map.size();
        } finally {
            lock.unlock();
        }
    }

    int getListSize() {
        lock.lock();
        try {
            return list.size();
        } finally {
            lock.unlock();
        }
    }

    private void putLocked(K key, V value) {
        CacheNode<K, V> existing = map.get(key);
        if (existing != null) {
            existing.value = value;
            list.moveToFirst(existing);
            return;
        }

        CacheNode<K, V> node = new CacheNode<>(key, value);
        map.put(key, node);
        list.addFirst(node);

        while (map.size() > capacity) {
            evictLruLocked();
        }
    }

    private void evictLruLocked() {
        CacheNode<K, V> evicted = list.removeLast();
        if (evicted != null) {
            map.remove(evicted.key);
            evictions++;
            String label = (evicted.value != null && labelOf != null)
                    ? labelOf.apply(evicted.value)
                    : null;
            lastEvictedPage = label != null ? label : evicted.key.toString();
        }
    }

    private CacheStats buildStatsLocked() {
        long totalRequests = hits + misses;
        double hitRatio = 0.0;
        if (totalRequests > 0) {
            hitRatio = BigDecimal.valueOf((double) hits * 100.0 / totalRequests)
                    .setScale(2, RoundingMode.HALF_UP)
                    .doubleValue();
        }
        return new CacheStats(
                capacity,
                maxCapacity,
                map.size(),
                hits,
                misses,
                totalRequests,
                hitRatio,
                evictions,
                lastEvictedPage
        );
    }

    private static void validateCapacity(int capacity, int maxCapacity) {
        if (capacity < 1 || capacity > maxCapacity) {
            throw new IllegalArgumentException(
                    "Cache capacity must be between 1 and " + maxCapacity + ", got " + capacity
            );
        }
    }
}
