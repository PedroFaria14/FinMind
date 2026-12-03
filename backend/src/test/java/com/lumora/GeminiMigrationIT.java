package com.lumora;

import java.sql.*;
import java.util.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.*;

/** V4 populated database upgraded in place, not a recreated schema or altered historical migration. */
@Testcontainers
class GeminiMigrationIT {
    @Container static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(TestImages.POSTGRES);
    @Test void upgradePreservesOldCommandsAndChecksumsAndOnlyAddsTheGeminiMode() throws Exception {
        Flyway.configure().dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .defaultSchema("public").target("4").load().migrate();
        try (var connection = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
            var owner = UUID.randomUUID();
            try (var insert = connection.prepareStatement("INSERT INTO lumora.users VALUES (?,?,?,'USER',now())")) {
                insert.setObject(1, owner); insert.setString(2, owner + "@example.com"); insert.setString(3, "fixture-only"); insert.executeUpdate();
            }
            var before = checksums(connection);
            command(connection, owner, "MOCK"); command(connection, owner, "OPENAI");
            assertThatThrownBy(() -> command(connection, owner, "GEMINI")).isInstanceOf(SQLException.class);
            var flyway = Flyway.configure().dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()).defaultSchema("public").load();
            flyway.migrate(); assertThat(flyway.validateWithResult().validationSuccessful).isTrue();
            assertThat(checksums(connection)).isEqualTo(before); command(connection, owner, "GEMINI");
            try (var query = connection.createStatement(); var rows = query.executeQuery("SELECT mode FROM lumora.assistant_commands ORDER BY mode")) {
                var modes = new ArrayList<String>(); while (rows.next()) modes.add(rows.getString(1));
                assertThat(modes).containsExactly("GEMINI", "MOCK", "OPENAI");
            }
            assertThatThrownBy(() -> command(connection, owner, "OTHER")).isInstanceOfSatisfying(SQLException.class,
                    error -> assertThat(error.getSQLState()).isEqualTo("23514"));
        }
    }
    private void command(Connection connection, UUID owner, String mode) throws SQLException {
        try (var insert = connection.prepareStatement("INSERT INTO lumora.assistant_commands (id,user_id,intent,status,mode,time_zone,message_key,created_at) VALUES (?,?,'CLARIFY','NEEDS_CLARIFICATION',?,'UTC','assistant.clarify',now())")) {
            insert.setObject(1, UUID.randomUUID()); insert.setObject(2, owner); insert.setString(3, mode); insert.executeUpdate();
        }
    }
    private Map<String, Integer> checksums(Connection connection) throws SQLException {
        var result = new HashMap<String, Integer>();
        try (var query = connection.createStatement(); var rows = query.executeQuery("SELECT version,checksum FROM public.flyway_schema_history WHERE version IN ('1','2','3','4')")) {
            while (rows.next()) result.put(rows.getString(1), rows.getInt(2));
        }
        assertThat(result).hasSize(4); return result;
    }
}
