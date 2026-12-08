package com.schema.loader.db;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers(disabledWithoutDocker = true)
class FlywayMigrationTest {

    @Container
    static final PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:16")
                    .withDatabaseName("schema_loader_test")
                    .withUsername("test")
                    .withPassword("test");

    @Test
    void initialMigrationCreatesExpectedTablesAndEnablesRls() throws Exception {
        Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration")
                .load()
                .migrate();

        try (Connection connection = DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
             Statement statement = connection.createStatement()) {

            Set<String> tables = new HashSet<>();
            try (ResultSet result = statement.executeQuery("""
                    SELECT table_name
                    FROM information_schema.tables
                    WHERE table_schema = 'public'
                      AND table_type = 'BASE TABLE'
                    """)) {
                while (result.next()) {
                    tables.add(result.getString("table_name"));
                }
            }

            assertTrue(tables.containsAll(Set.of(
                    "applications", "schemas", "schema_versions", "flyway_schema_history"
            )));

            try (ResultSet result = statement.executeQuery("""
                    SELECT c.relname, c.relrowsecurity
                    FROM pg_class c
                    JOIN pg_namespace n ON n.oid = c.relnamespace
                    WHERE n.nspname = 'public'
                      AND c.relname IN ('applications', 'schemas', 'schema_versions')
                    """)) {
                int checked = 0;
                while (result.next()) {
                    assertTrue(result.getBoolean("relrowsecurity"),
                            "RLS should be enabled for " + result.getString("relname"));
                    checked++;
                }
                assertTrue(checked == 3, "Expected to verify RLS on all three application tables");
            }
        }
    }
}
