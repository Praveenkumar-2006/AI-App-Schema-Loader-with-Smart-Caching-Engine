package com.schema.loader.cache;

public class CacheNode<K, V> {

    final K key;
    V value;
    CacheNode<K, V> prev;
    CacheNode<K, V> next;

    CacheNode(K key, V value) {
        this.key = key;
        this.value = value;
    }

    public K getKey() {
        return key;
    }

    public V getValue() {
        return value;
    }
}
