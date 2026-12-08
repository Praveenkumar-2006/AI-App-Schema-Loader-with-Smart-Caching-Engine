package com.schema.loader.cache;

import com.schema.loader.model.Page;

import java.util.ArrayList;
import java.util.List;



public class DoublyLinkedList {

    private final CacheNode head;
    private final CacheNode tail;
    private int size;

    public DoublyLinkedList() {
        this.head = new CacheNode(null, null);
        this.tail = new CacheNode(null, null);
        this.head.next = this.tail;
        this.tail.prev = this.head;
        this.size = 0;
    }

    public void addFirst(CacheNode node) {
        if (node == null) {
            return;
        }
        CacheNode oldFirst = head.next;
        node.prev = head;
        node.next = oldFirst;
        head.next = node;
        oldFirst.prev = node;
        size++;
    }

    public void remove(CacheNode node) {
        if (node == null || node == head || node == tail || node.prev == null || node.next == null) {
            return;
        }
        node.prev.next = node.next;
        node.next.prev = node.prev;
        node.prev = null;
        node.next = null;
        size--;
    }

    public void moveToFirst(CacheNode node) {
        if (node == null || node == head || node == tail) {
            return;
        }
        if (head.next == node) {
            return;
        }
        remove(node);
        addFirst(node);
    }

    public CacheNode removeLast() {
        if (size == 0 || tail.prev == head) {
            return null;
        }
        CacheNode lru = tail.prev;
        remove(lru);
        return lru;
    }

    public void clear() {
        CacheNode current = head.next;
        while (current != tail) {
            CacheNode next = current.next;
            current.prev = null;
            current.next = null;
            current = next;
        }
        head.next = tail;
        tail.prev = head;
        size = 0;
    }

    public List<Page> toList() {
        List<Page> pages = new ArrayList<>(size);
        CacheNode current = head.next;
        while (current != tail) {
            pages.add(current.value);
            current = current.next;
        }
        return pages;
    }

    public int size() {
        return size;
    }
}
