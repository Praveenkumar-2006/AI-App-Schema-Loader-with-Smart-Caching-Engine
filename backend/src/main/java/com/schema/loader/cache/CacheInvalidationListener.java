package com.schema.loader.cache;

import com.schema.loader.event.PagesChangedEvent;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.UUID;

@Component
public class CacheInvalidationListener {

    private final LRUCache<UUID, CachedPage> pageSchemaCache;

    public CacheInvalidationListener(
            @Qualifier("pageSchemaCache") LRUCache<UUID, CachedPage> pageSchemaCache) {
        this.pageSchemaCache = pageSchemaCache;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPagesChanged(PagesChangedEvent event) {
        if (event != null && event.ids() != null && !event.ids().isEmpty()) {
            pageSchemaCache.invalidateAll(event.ids());
        }
    }
}
