package com.schema.loader.cache;

import com.schema.loader.model.Page;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class DoublyLinkedListTest {

    private Page page(String id) {
        return new Page(id, "Page " + id, List.of(), List.of());
    }

    @Test
    void emptyList_removeLastReturnsNull() {
        DoublyLinkedList<String, Page> list = new DoublyLinkedList<>();
        assertEquals(0, list.size());
        assertNull(list.removeLast());
        assertEquals(List.of(), list.toList());
    }

    @Test
    void addFirst_maintainsMruToLruOrder() {
        DoublyLinkedList<String, Page> list = new DoublyLinkedList<>();
        list.addFirst(new CacheNode<>("p1", page("p1")));
        list.addFirst(new CacheNode<>("p2", page("p2")));
        list.addFirst(new CacheNode<>("p3", page("p3")));

        assertEquals(3, list.size());
        List<String> ids = list.toList().stream().map(Page::getPageId).toList();
        assertEquals(List.of("p3", "p2", "p1"), ids);
    }

    @Test
    void moveToFirst_movesTailOrMiddleToHead() {
        DoublyLinkedList<String, Page> list = new DoublyLinkedList<>();
        CacheNode<String, Page> n1 = new CacheNode<>("p1", page("p1"));
        CacheNode<String, Page> n2 = new CacheNode<>("p2", page("p2"));
        CacheNode<String, Page> n3 = new CacheNode<>("p3", page("p3"));
        list.addFirst(n1);
        list.addFirst(n2);
        list.addFirst(n3); // order: p3, p2, p1

        list.moveToFirst(n1); // move tail -> p1, p3, p2
        assertEquals(List.of("p1", "p3", "p2"), list.toList().stream().map(Page::getPageId).toList());

        list.moveToFirst(n3); // move middle -> p3, p1, p2
        assertEquals(List.of("p3", "p1", "p2"), list.toList().stream().map(Page::getPageId).toList());

        list.moveToFirst(n3); // already head -> unchanged
        assertEquals(List.of("p3", "p1", "p2"), list.toList().stream().map(Page::getPageId).toList());
    }

    @Test
    void removeAndRemoveLast_updateSizeAndLinks() {
        DoublyLinkedList<String, Page> list = new DoublyLinkedList<>();
        CacheNode<String, Page> n1 = new CacheNode<>("p1", page("p1"));
        CacheNode<String, Page> n2 = new CacheNode<>("p2", page("p2"));
        CacheNode<String, Page> n3 = new CacheNode<>("p3", page("p3"));
        list.addFirst(n1);
        list.addFirst(n2);
        list.addFirst(n3); // p3, p2, p1

        list.remove(n2);
        assertEquals(2, list.size());
        assertEquals(List.of("p3", "p1"), list.toList().stream().map(Page::getPageId).toList());

        CacheNode<String, Page> last = list.removeLast();
        assertEquals("p1", last.getKey());
        assertEquals(1, list.size());

        CacheNode<String, Page> only = list.removeLast();
        assertEquals("p3", only.getKey());
        assertEquals(0, list.size());
        assertNull(list.removeLast());
    }

    @Test
    void clear_emptiesList() {
        DoublyLinkedList<String, Page> list = new DoublyLinkedList<>();
        list.addFirst(new CacheNode<>("p1", page("p1")));
        list.addFirst(new CacheNode<>("p2", page("p2")));

        list.clear();
        assertEquals(0, list.size());
        assertEquals(List.of(), list.toList());
    }
}
