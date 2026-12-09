package com.schema.loader.cache;

import java.util.ArrayList;
import java.util.List;

public class DoublyLinkedList<K, V> {

    private final CacheNode<K, V> head;
    private final CacheNode<K, V> tail;
    private int size;

    public DoublyLinkedList() {
        this.head = new CacheNode<>(null, null);
        this.tail = new CacheNode<>(null, null);
        this.head.next = this.tail;
        this.tail.prev = this.head;
        this.size = 0;
    }

    public void addFirst(CacheNode<K, V> node) {
        if (node == null) {
            return;
        }
        CacheNode<K, V> oldFirst = head.next;
        node.prev = head;
        node.next = oldFirst;
        head.next = node;
        oldFirst.prev = node;
        size++;
    }

    public void remove(CacheNode<K, V> node) {
        if (node == null || node == head || node == tail || node.prev == null || node.next == null) {
            return;
        }
        node.prev.next = node.next;
        node.next.prev = node.prev;
        node.prev = null;
        node.next = null;
        size--;
    }

    public void moveToFirst(CacheNode<K, V> node) {
        if (node == null || node == head || node == tail) {
            return;
        }
        if (head.next == node) {
            return;
        }
        remove(node);
        addFirst(node);
    }

    public CacheNode<K, V> removeLast() {
        if (size == 0 || tail.prev == head) {
            return null;
        }
        CacheNode<K, V> lru = tail.prev;
        remove(lru);
        return lru;
    }

    public void clear() {
        CacheNode<K, V> current = head.next;
        while (current != tail) {
            CacheNode<K, V> next = current.next;
            current.prev = null;
            current.next = null;
            current = next;
        }
        head.next = tail;
        tail.prev = head;
        size = 0;
    }

    public List<V> toList() {
        List<V> values = new ArrayList<>(size);
        CacheNode<K, V> current = head.next;
        while (current != tail) {
            values.add(current.value);
            current = current.next;
        }
        return values;
    }

    public int size() {
        return size;
    }
}
