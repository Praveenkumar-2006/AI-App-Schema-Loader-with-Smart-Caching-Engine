package com.schema.loader.persistence;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.schema.loader.cache.CachedPage;
import com.schema.loader.cache.LRUCache;
import com.schema.loader.dto.PageSchemaVersionSummaryResponse;
import com.schema.loader.dto.RestorePageVersionRequest;
import com.schema.loader.dto.UpdatePageSchemaRequest;
import com.schema.loader.exception.ConflictException;
import com.schema.loader.persistence.entity.ApplicationEntity;
import com.schema.loader.persistence.entity.PageSchemaEntity;
import com.schema.loader.persistence.repository.ApplicationRepository;
import com.schema.loader.persistence.repository.PageSchemaRepository;
import com.schema.loader.service.ApplicationService;
import com.schema.loader.service.PageSchemaReader;
import com.schema.loader.service.PageSchemaService;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;

@SpringBootTest(properties = "app.storage.delay-ms=250")
@Testcontainers(disabledWithoutDocker = true)
class PageSchemaConcurrencyIntegrationTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Container
    static final PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:16")
                    .withDatabaseName("schema_loader_concurrency_test")
                    .withUsername("test")
                    .withPassword("test");

    @DynamicPropertySource
    static void registerDatasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.flyway.url", postgres::getJdbcUrl);
        registry.add("spring.flyway.user", postgres::getUsername);
        registry.add("spring.flyway.password", postgres::getPassword);
    }

    @Autowired
    private ApplicationRepository applicationRepository;

    @Autowired
    private PageSchemaRepository pageSchemaRepository;

    @Autowired
    private ApplicationService applicationService;

    @Autowired
    private PageSchemaService pageSchemaService;

    @MockitoSpyBean
    private PageSchemaReader pageSchemaReader;

    @Autowired
    @Qualifier("pageSchemaCache")
    private LRUCache<UUID, CachedPage> pageSchemaCache;

    @Autowired
    private DataSource dataSource;

    @BeforeEach
    void setUp() {
        reset(pageSchemaReader);
        pageSchemaCache.clear();
        applicationRepository.deleteAll();
    }

    @Test
    void staleFillRace_updateAndAfterCommitInvalidationPreventsStaleCachePut() throws Exception {
        ApplicationEntity app = createApp("Stale Fill App " + UUID.randomUUID());
        PageSchemaEntity page = createPage(app, "Original", 0, "{\"v\":1}");
        UUID pageId = page.getId();

        CountDownLatch readCompleted = new CountDownLatch(1);
        CountDownLatch allowMissToProceed = new CountDownLatch(1);
        AtomicInteger readerCalls = new AtomicInteger(0);

        doAnswer(inv -> {
            CachedPage result = (CachedPage) inv.callRealMethod();
            if (readerCalls.incrementAndGet() == 1) {
                readCompleted.countDown();
                assertTrue(allowMissToProceed.await(5, TimeUnit.SECONDS));
            }
            return result;
        }).when(pageSchemaReader).loadPage(pageId);

        CompletableFuture<PageSchemaService.PageReadResult> inflightMiss =
                CompletableFuture.supplyAsync(() -> pageSchemaService.getPage(pageId));

        assertTrue(readCompleted.await(5, TimeUnit.SECONDS));

        pageSchemaService.updatePage(pageId, new UpdatePageSchemaRequest(
                "Updated",
                OBJECT_MAPPER.readTree("{\"v\":2}"),
                1,
                "Concurrent update"
        ));

        allowMissToProceed.countDown();
        inflightMiss.get(5, TimeUnit.SECONDS);

        // Stale miss must NOT have populated the cache with "Original"
        assertNull(pageSchemaCache.get(pageId));

        PageSchemaService.PageReadResult fresh = pageSchemaService.getPage(pageId);
        assertEquals("Updated", fresh.page().pageName());
        assertEquals(2, fresh.page().version());
    }

    @Test
    void lockTest_hitReturnsImmediatelyAndNoDbConnectionHeldDuringDelay() throws Exception {
        ApplicationEntity app = createApp("Lock Test App " + UUID.randomUUID());
        PageSchemaEntity pageA = createPage(app, "Page A", 0, "{}");
        PageSchemaEntity pageB = createPage(app, "Page B", 1, "{}");

        // Warm pageB so it is a HIT
        pageSchemaService.getPage(pageB.getId());

        CountDownLatch readAFinished = new CountDownLatch(1);
        doAnswer(inv -> {
            Object res = inv.callRealMethod();
            readAFinished.countDown();
            return res;
        }).when(pageSchemaReader).loadPage(pageA.getId());

        CompletableFuture<PageSchemaService.PageReadResult> missA =
                CompletableFuture.supplyAsync(() -> pageSchemaService.getPage(pageA.getId()));

        assertTrue(readAFinished.await(5, TimeUnit.SECONDS));

        // While Thread A is in the 250ms simulated delay, pageB hit must be immediate
        long startNs = System.nanoTime();
        PageSchemaService.PageReadResult hitB = pageSchemaService.getPage(pageB.getId());
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs);

        assertTrue(hitB.cacheHit());
        assertTrue(elapsedMs < 150, "Cache hit should return well under 250ms delay, took " + elapsedMs + "ms");

        if (dataSource instanceof HikariDataSource hikari) {
            // Wait briefly for the @Transactional proxy of loadPage to return and release the connection
            // while missA is still sleeping in the 250ms delay
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(100);
            while (hikari.getHikariPoolMXBean().getActiveConnections() > 0 && System.nanoTime() < deadline) {
                Thread.onSpinWait();
            }
            assertFalse(missA.isDone(), "missA should still be in simulated delay");
            assertEquals(0, hikari.getHikariPoolMXBean().getActiveConnections(),
                    "No JDBC connection may be held while sleeping");
        }

        missA.get(5, TimeUnit.SECONDS);
    }

    @Test
    void concurrentMissesForSamePage_createNoDuplicateCacheNodes() throws Exception {
        ApplicationEntity app = createApp("Concurrent Miss App " + UUID.randomUUID());
        PageSchemaEntity page = createPage(app, "Shared Page", 0, "{}");
        UUID pageId = page.getId();

        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch startGate = new CountDownLatch(1);
        List<Future<PageSchemaService.PageReadResult>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                startGate.await();
                return pageSchemaService.getPage(pageId);
            }));
        }

        startGate.countDown();
        for (Future<PageSchemaService.PageReadResult> f : futures) {
            assertEquals("Shared Page", f.get(5, TimeUnit.SECONDS).page().pageName());
        }
        pool.shutdown();
        assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS));

        assertEquals(1, pageSchemaCache.getStats().currentSize());
        assertEquals(1, pageSchemaCache.getPages().size());
    }

    @Test
    void deletingApplicationWhileMissInFlight_doesNotLeavePageCached() throws Exception {
        ApplicationEntity app = createApp("Delete Race App " + UUID.randomUUID());
        PageSchemaEntity page = createPage(app, "Doomed Page", 0, "{}");
        UUID pageId = page.getId();

        CountDownLatch readCompleted = new CountDownLatch(1);
        CountDownLatch allowMissToProceed = new CountDownLatch(1);

        doAnswer(inv -> {
            Object res = inv.callRealMethod();
            readCompleted.countDown();
            assertTrue(allowMissToProceed.await(5, TimeUnit.SECONDS));
            return res;
        }).when(pageSchemaReader).loadPage(pageId);

        CompletableFuture<PageSchemaService.PageReadResult> inflightMiss =
                CompletableFuture.supplyAsync(() -> pageSchemaService.getPage(pageId));

        assertTrue(readCompleted.await(5, TimeUnit.SECONDS));

        applicationService.deleteApplication(app.getId());

        allowMissToProceed.countDown();
        inflightMiss.get(5, TimeUnit.SECONDS);

        assertNull(pageSchemaCache.get(pageId));
    }

    @Test
    void concurrentRestoreAndEdit_exactlyOneWinsAndHistoryRemainsConsistent() throws Exception {
        ApplicationEntity app = createApp("Restore Race App " + UUID.randomUUID());
        PageSchemaEntity page = createPage(app, "Initial", 0, "{\"v\":1}");
        UUID pageId = page.getId();

        // Advance to v2 so snapshot 1 exists
        pageSchemaService.updatePage(pageId, new UpdatePageSchemaRequest(
                "Edited", OBJECT_MAPPER.readTree("{\"v\":2}"), 1, "edit 1"));
        // Warm cache at v2
        pageSchemaService.getPage(pageId);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);

        CompletableFuture<Boolean> restoreFuture = CompletableFuture.supplyAsync(() -> {
            ready.countDown();
            try {
                go.await();
                pageSchemaService.restoreVersion(pageId, 1, new RestorePageVersionRequest(2, "restore"));
                return true;
            } catch (ConflictException
                     | ObjectOptimisticLockingFailureException
                     | DataIntegrityViolationException ex) {
                return false;
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return false;
            }
        });

        com.fasterxml.jackson.databind.JsonNode editTree = OBJECT_MAPPER.readTree("{\"v\":3}");
        CompletableFuture<Boolean> editFuture = CompletableFuture.supplyAsync(() -> {
            ready.countDown();
            try {
                go.await();
                pageSchemaService.updatePage(pageId, new UpdatePageSchemaRequest(
                        "Concurrent Edit", editTree, 2, "edit 2"));
                return true;
            } catch (ConflictException
                     | ObjectOptimisticLockingFailureException
                     | DataIntegrityViolationException ex) {
                return false;
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return false;
            }
        });

        assertTrue(ready.await(5, TimeUnit.SECONDS));
        go.countDown();

        boolean restoreWon = restoreFuture.get(5, TimeUnit.SECONDS);
        boolean editWon = editFuture.get(5, TimeUnit.SECONDS);

        assertTrue(restoreWon ^ editWon, "Exactly one of restore or edit must win");

        PageSchemaEntity live = pageSchemaRepository.findById(pageId).orElseThrow();
        assertEquals(3, live.getVersion());

        List<PageSchemaVersionSummaryResponse> history = pageSchemaService.listVersions(pageId);
        assertEquals(2, history.size());
        assertEquals(2, history.get(0).versionNumber());
        assertEquals(1, history.get(1).versionNumber());

        // Cache was invalidated on commit; next read returns live v3
        assertNull(pageSchemaCache.get(pageId));
        PageSchemaService.PageReadResult after = pageSchemaService.getPage(pageId);
        assertEquals(3, after.page().version());
        assertEquals(live.getPageName(), after.page().pageName());
    }

    private ApplicationEntity createApp(String name) {
        ApplicationEntity app = new ApplicationEntity();
        app.setName(name);
        app.setDescription("Concurrency test app");
        app.setCategory("Test");
        return applicationRepository.saveAndFlush(app);
    }

    private PageSchemaEntity createPage(ApplicationEntity app, String pageName, int order, String json) throws Exception {
        PageSchemaEntity page = new PageSchemaEntity();
        page.setApplication(app);
        page.setPageName(pageName);
        page.setPageOrder(order);
        page.setSchemaJson(OBJECT_MAPPER.readTree(json));
        return pageSchemaRepository.saveAndFlush(page);
    }
}
