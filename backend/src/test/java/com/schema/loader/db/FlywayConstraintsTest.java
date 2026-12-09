package com.schema.loader.db;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers(disabledWithoutDocker = true)
class FlywayConstraintsTest {

    @Container
    static final PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:16")
                    .withDatabaseName("schema_loader_constraints_test")
                    .withUsername("test")
                    .withPassword("test");

    @BeforeAll
    static void createRolesAndMigrate() throws Exception {
        try (Connection connection = openConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE ROLE anon NOLOGIN");
            statement.execute("CREATE ROLE authenticated NOLOGIN");
        }

        Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration")
                .load()
                .migrate();
    }

    @Test
    void anonAndAuthenticatedHaveNoTablePrivileges() throws Exception {
        List<String> roles = List.of("anon", "authenticated");
        List<String> tables = List.of("applications", "schemas", "schema_versions");
        List<String> privileges = List.of("SELECT", "INSERT", "UPDATE", "DELETE");

        try (Connection connection = openConnection();
             PreparedStatement ps = connection.prepareStatement(
                     "SELECT has_table_privilege(?, ?, ?)")) {
            for (String role : roles) {
                for (String table : tables) {
                    for (String privilege : privileges) {
                        ps.setString(1, role);
                        ps.setString(2, table);
                        ps.setString(3, privilege);
                        try (ResultSet rs = ps.executeQuery()) {
                            assertTrue(rs.next());
                            assertFalse(rs.getBoolean(1),
                                    role + " must not have " + privilege + " on " + table);
                        }
                    }
                }
            }
        }
    }

    @Test
    void applicationNamesAreUniqueCaseInsensitively() throws Exception {
        try (Connection connection = openConnection()) {
            insertApplication(connection, "Clinic Portal");
            SQLException ex = assertThrows(SQLException.class,
                    () -> insertApplication(connection, "clinic portal"));
            assertEquals("23505", ex.getSQLState());
        }
    }

    @Test
    void duplicatePageNameOrOrderRejectedWithinAppButAllowedAcrossApps() throws Exception {
        try (Connection connection = openConnection()) {
            UUID app1 = insertApplication(connection, "App One " + UUID.randomUUID());
            UUID app2 = insertApplication(connection, "App Two " + UUID.randomUUID());

            insertSchema(connection, app1, "Patients", 0, "{}", 1);

            SQLException dupName = assertThrows(SQLException.class,
                    () -> insertSchema(connection, app1, "Patients", 1, "{}", 1));
            assertEquals("23505", dupName.getSQLState());

            SQLException dupOrder = assertThrows(SQLException.class,
                    () -> insertSchema(connection, app1, "Doctors", 0, "{}", 1));
            assertEquals("23505", dupOrder.getSQLState());

            // Same page_name and page_order in a different application must succeed
            insertSchema(connection, app2, "Patients", 0, "{}", 1);
        }
    }

    @Test
    void swappingPageOrderInsideSingleTransactionSucceeds() throws Exception {
        try (Connection connection = openConnection()) {
            UUID appId = insertApplication(connection, "Swap App " + UUID.randomUUID());
            UUID pageA = insertSchema(connection, appId, "Page A", 0, "{}", 1);
            UUID pageB = insertSchema(connection, appId, "Page B", 1, "{}", 1);

            connection.setAutoCommit(false);
            try {
                try (PreparedStatement ps = connection.prepareStatement(
                        "UPDATE schemas SET page_order = ? WHERE id = ?")) {
                    ps.setInt(1, 1);
                    ps.setObject(2, pageA);
                    ps.executeUpdate();

                    ps.setInt(1, 0);
                    ps.setObject(2, pageB);
                    ps.executeUpdate();
                }
                connection.commit();
            } finally {
                connection.setAutoCommit(true);
            }

            assertEquals(1, getPageOrder(connection, pageA));
            assertEquals(0, getPageOrder(connection, pageB));
        }
    }

    @Test
    void schemaJsonMustBeObjectAndVersionMustBePositive() throws Exception {
        try (Connection connection = openConnection()) {
            UUID appId = insertApplication(connection, "Check App " + UUID.randomUUID());

            SQLException arrayRejected = assertThrows(SQLException.class,
                    () -> insertSchema(connection, appId, "Bad Json", 0, "[]", 1));
            assertEquals("23514", arrayRejected.getSQLState());

            SQLException zeroVersionRejected = assertThrows(SQLException.class,
                    () -> insertSchema(connection, appId, "Bad Version", 1, "{}", 0));
            assertEquals("23514", zeroVersionRejected.getSQLState());
        }
    }

    @Test
    void deletingApplicationCascadesToSchemasAndSchemaVersions() throws Exception {
        try (Connection connection = openConnection()) {
            UUID appId = insertApplication(connection, "Cascade App " + UUID.randomUUID());
            UUID schemaId = insertSchema(connection, appId, "Overview", 0, "{}", 1);

            try (PreparedStatement ps = connection.prepareStatement(
                    "INSERT INTO schema_versions (schema_id, version_number, page_name, schema_snapshot, change_summary) "
                            + "VALUES (?, 1, 'Overview', '{}'::jsonb, 'initial')")) {
                ps.setObject(1, schemaId);
                ps.executeUpdate();
            }

            assertEquals(1, countRows(connection, "SELECT COUNT(*) FROM schemas WHERE application_id = ?", appId));
            assertEquals(1, countRows(connection, "SELECT COUNT(*) FROM schema_versions WHERE schema_id = ?", schemaId));

            try (PreparedStatement ps = connection.prepareStatement("DELETE FROM applications WHERE id = ?")) {
                ps.setObject(1, appId);
                ps.executeUpdate();
            }

            assertEquals(0, countRows(connection, "SELECT COUNT(*) FROM schemas WHERE application_id = ?", appId));
            assertEquals(0, countRows(connection, "SELECT COUNT(*) FROM schema_versions WHERE schema_id = ?", schemaId));
        }
    }

    @Test
    void updatingRowAdvancesUpdatedAt() throws Exception {
        try (Connection connection = openConnection()) {
            UUID appId = insertApplication(connection, "Trigger App " + UUID.randomUUID());
            UUID schemaId = insertSchema(connection, appId, "Trigger Page", 0, "{}", 1);

            OffsetDateTime appBefore = getUpdatedAt(connection, "applications", appId);
            OffsetDateTime schemaBefore = getUpdatedAt(connection, "schemas", schemaId);

            try (Statement st = connection.createStatement()) {
                st.execute("SELECT pg_sleep(0.05)");
            }

            try (PreparedStatement ps = connection.prepareStatement(
                    "UPDATE applications SET description = 'updated' WHERE id = ?")) {
                ps.setObject(1, appId);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = connection.prepareStatement(
                    "UPDATE schemas SET version = 2 WHERE id = ?")) {
                ps.setObject(1, schemaId);
                ps.executeUpdate();
            }

            OffsetDateTime appAfter = getUpdatedAt(connection, "applications", appId);
            OffsetDateTime schemaAfter = getUpdatedAt(connection, "schemas", schemaId);

            assertTrue(appAfter.isAfter(appBefore), "applications.updated_at should advance on update");
            assertTrue(schemaAfter.isAfter(schemaBefore), "schemas.updated_at should advance on update");
        }
    }

    private static Connection openConnection() throws SQLException {
        return DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    }

    private static UUID insertApplication(Connection connection, String name) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO applications (name) VALUES (?) RETURNING id")) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getObject(1, UUID.class);
            }
        }
    }

    private static UUID insertSchema(
            Connection connection,
            UUID applicationId,
            String pageName,
            int pageOrder,
            String json,
            int version) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO schemas (application_id, page_name, page_order, schema_json, version) "
                        + "VALUES (?, ?, ?, ?::jsonb, ?) RETURNING id")) {
            ps.setObject(1, applicationId);
            ps.setString(2, pageName);
            ps.setInt(3, pageOrder);
            ps.setString(4, json);
            ps.setInt(5, version);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getObject(1, UUID.class);
            }
        }
    }

    private static int getPageOrder(Connection connection, UUID schemaId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT page_order FROM schemas WHERE id = ?")) {
            ps.setObject(1, schemaId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private static int countRows(Connection connection, String sql, UUID id) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setObject(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private static OffsetDateTime getUpdatedAt(Connection connection, String table, UUID id) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT updated_at FROM " + table + " WHERE id = ?")) {
            ps.setObject(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getObject(1, OffsetDateTime.class);
            }
        }
    }
}
