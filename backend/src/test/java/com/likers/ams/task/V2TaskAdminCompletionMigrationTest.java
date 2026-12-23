package com.likers.ams.task;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Applies the real V2 script to the pre-V2 ("V1") shape of task_assignment.
 *
 * <p>The repository has no V1 migration file, so the V1 schema is rebuilt from the
 * pre-V2 task_assignment definition in database/create_tables.sql. Docker/Testcontainers
 * is not available in this environment, so the test runs on H2 in MySQL mode.</p>
 *
 * <p>H2 cannot parse MySQL's multi-clause "ALTER TABLE ... ADD COLUMN a, ADD COLUMN b".
 * Only that statement is split into its clauses; every clause still comes from the
 * V2 file itself (nothing is hand-copied).</p>
 */
class V2TaskAdminCompletionMigrationTest {

    @Test
    void v2AppliesOnThePreV2SchemaAndBackfillsLegacyDoneRows() throws Exception {
        try (Connection connection = DriverManager.getConnection(
                "jdbc:h2:mem:v2migration;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
                "sa",
                "")) {
            createV1Schema(connection);

            for (String statement : v2Statements()) {
                try (Statement jdbc = connection.createStatement()) {
                    jdbc.execute(statement);
                }
            }

            assertThat(column(connection, "completed_at_utc").getString("is_nullable")).isEqualTo("YES");
            assertThat(column(connection, "completed_at_utc").getString("data_type"))
                    .containsIgnoringCase("TIMESTAMP");
            assertThat(column(connection, "completed_by").getString("is_nullable")).isEqualTo("YES");
            assertThat(column(connection, "completed_by").getString("data_type"))
                    .containsIgnoringCase("BIGINT");
            assertThat(column(connection, "admin_note").getString("is_nullable")).isEqualTo("YES");
            assertThat(column(connection, "admin_note").getInt("character_maximum_length")).isEqualTo(1000);

            try (Statement jdbc = connection.createStatement();
                 ResultSet rows = jdbc.executeQuery(
                         "SELECT status, completed_at_utc, completed_by FROM task_assignment ORDER BY id")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString("status")).isEqualTo("DONE");
                assertThat(rows.getTimestamp("completed_at_utc")).isEqualTo(
                        Timestamp.valueOf(LocalDateTime.of(2026, 12, 2, 11, 22, 33)));
                assertThat(rows.getObject("completed_by")).isNull();
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString("status")).isEqualTo("TODO");
                assertThat(rows.getTimestamp("completed_at_utc")).isNull();
            }

            try (Statement jdbc = connection.createStatement()) {
                assertThatThrownBy(() -> jdbc.executeUpdate(
                        "UPDATE task_assignment SET completed_by = 999 WHERE id = 1"))
                        .isInstanceOf(SQLException.class);
                assertThat(jdbc.executeUpdate(
                        "UPDATE task_assignment SET completed_by = 2 WHERE id = 1")).isEqualTo(1);
            }

            try (PreparedStatement jdbc = connection.prepareStatement(
                    "SELECT COUNT(*) FROM information_schema.indexes "
                            + "WHERE table_name = ? AND index_name = ?")) {
                jdbc.setString(1, "task_assignment");
                jdbc.setString(2, "idx_task_assignment_completed");
                try (ResultSet index = jdbc.executeQuery()) {
                    index.next();
                    assertThat(index.getInt(1)).isEqualTo(1);
                }
            }
        }
    }

    private ResultSet column(Connection connection, String columnName) throws SQLException {
        PreparedStatement statement = connection.prepareStatement(
                "SELECT * FROM information_schema.columns "
                        + "WHERE table_name = 'task_assignment' AND column_name = ?");
        statement.setString(1, columnName);
        ResultSet columns = statement.executeQuery();
        assertThat(columns.next()).as("column %s exists", columnName).isTrue();
        return columns;
    }

    /** The pre-V2 task_assignment shape (database/create_tables.sql) plus its parent tables. */
    private void createV1Schema(Connection connection) throws SQLException {
        try (Statement jdbc = connection.createStatement()) {
            jdbc.execute("CREATE TABLE employee_account (id BIGINT NOT NULL, PRIMARY KEY (id))");
            jdbc.execute("CREATE TABLE task (id BIGINT NOT NULL, PRIMARY KEY (id))");
            jdbc.execute("""
                    CREATE TABLE task_assignment (
                      id BIGINT NOT NULL AUTO_INCREMENT,
                      task_id BIGINT NOT NULL,
                      employee_id BIGINT NOT NULL,
                      assigned_by BIGINT NOT NULL,
                      scheduled_for DATE NOT NULL,
                      assigned_at_utc DATETIME(6) NOT NULL,
                      updated_at_utc DATETIME(6) NOT NULL,
                      task_title_snapshot VARCHAR(240) NOT NULL,
                      status VARCHAR(20) NOT NULL,
                      effective_due_on DATE DEFAULT NULL,
                      PRIMARY KEY (id),
                      CONSTRAINT fk_ta_task FOREIGN KEY (task_id) REFERENCES task (id),
                      CONSTRAINT fk_ta_employee FOREIGN KEY (employee_id) REFERENCES employee_account (id),
                      CONSTRAINT fk_ta_assigned_by FOREIGN KEY (assigned_by) REFERENCES employee_account (id)
                    )
                    """);
            jdbc.execute("INSERT INTO employee_account (id) VALUES (1), (2)");
            jdbc.execute("INSERT INTO task (id) VALUES (10)");
            jdbc.execute("""
                    INSERT INTO task_assignment
                      (task_id, employee_id, assigned_by, scheduled_for, assigned_at_utc,
                       updated_at_utc, task_title_snapshot, status)
                    VALUES
                      (10, 1, 2, DATE '2026-12-01', TIMESTAMP '2026-12-01 10:00:00',
                       TIMESTAMP '2026-12-02 11:22:33', 'legacy done', 'DONE'),
                      (10, 1, 2, DATE '2026-12-01', TIMESTAMP '2026-12-01 10:00:00',
                       TIMESTAMP '2026-12-02 11:22:33', 'legacy todo', 'TODO')
                    """);
        }
    }

    private List<String> v2Statements() throws Exception {
        String script;
        try (InputStream stream = getClass().getResourceAsStream(
                "/db/migration/V2__task_admin_completion.sql")) {
            assertThat(stream).as("V2 migration is on the test classpath").isNotNull();
            script = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        StringBuilder withoutComments = new StringBuilder();
        for (String line : script.split("\\R")) {
            if (!line.trim().startsWith("--")) {
                withoutComments.append(line).append('\n');
            }
        }
        List<String> statements = new ArrayList<>();
        for (String raw : withoutComments.toString().split(";")) {
            String statement = raw.trim();
            if (statement.isEmpty()) {
                continue;
            }
            if (statement.regionMatches(true, 0, "ALTER TABLE", 0, "ALTER TABLE".length())
                    && statement.toUpperCase().contains("ADD COLUMN")) {
                String table = statement.split("\\s+")[2];
                String[] clauses = statement.split("(?i),\\s*(?=ADD\\s)");
                statements.add(clauses[0].trim());
                for (int i = 1; i < clauses.length; i++) {
                    statements.add("ALTER TABLE " + table + " " + clauses[i].trim());
                }
            } else {
                statements.add(statement);
            }
        }
        return statements;
    }
}
