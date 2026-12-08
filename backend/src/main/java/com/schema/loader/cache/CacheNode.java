package com.schema.loader.cache;

import com.schema.loader.model.Page;

public class CacheNode {

    final String key;
    Page value;
    CacheNode prev;
    CacheNode next;

    CacheNode(String key, Page value) {
        this.key = key;
        this.value = value;
    }

    public String getKey() {
        return key;
    }

    public Page getValue() {
        return value;
    }
}
