package com.schema.loader.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.schema.loader.cache.CachedPage;
import com.schema.loader.cache.LRUCache;
import com.schema.loader.model.Page;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.UUID;

@Configuration
public class AppConfig {

    @Bean
    public ObjectMapper objectMapper() {
        return new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .enable(SerializationFeature.INDENT_OUTPUT);
    }

    @Bean(name = "lruCache")
    public LRUCache<String, Page> lruCache(
            @Value("${app.cache.default-capacity:4}") int defaultCapacity,
            @Value("${app.cache.max-capacity:100}") int maxCapacity) {
        return new LRUCache<>(defaultCapacity, maxCapacity, Page::getPageName);
    }

    @Bean(name = "pageSchemaCache")
    public LRUCache<UUID, CachedPage> pageSchemaCache(
            @Value("${app.cache.default-capacity:4}") int defaultCapacity,
            @Value("${app.cache.max-capacity:100}") int maxCapacity) {
        return new LRUCache<>(
                defaultCapacity,
                maxCapacity,
                page -> page.applicationName() + " / " + page.pageName()
        );
    }
}
