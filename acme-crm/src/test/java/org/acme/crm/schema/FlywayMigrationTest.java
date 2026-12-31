package org.acme.crm.schema;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FlywayMigrationTest {

    @Inject
    DataSource dataSource;

    @Inject
    Flyway flyway;

    @Test
    void ac1MigrationsFromBothLocationsCreateTheTables() throws SQLException {
        assertThat(tables()).contains("interaction", "retention_task", "hail_offer", "audit_log");
        assertThat(appliedScripts()).anyMatch(s -> s.contains("audit_log"));
        assertThat(appliedScripts()).hasSizeGreaterThanOrEqualTo(2);
    }

    @Test
    void ac2AStartOnMigratedTablesRunsNothingAndKeepsTheRows() throws SQLException {
        try (var c = dataSource.getConnection(); var st = c.createStatement()) {
            st.executeUpdate("insert into audit_log (id, subject, actor, action, details, recordedAt) "
                    + "values (nextval('audit_log_seq'), 's', 'a', 'x', 'd', now())");
        }
        List<String> before = appliedScripts();

        assertThat(flyway.migrate().migrationsExecuted).isZero();

        assertThat(appliedScripts()).isEqualTo(before);
        try (var c = dataSource.getConnection(); var st = c.createStatement();
                var rs = st.executeQuery("select count(*) from audit_log where subject = 's'")) {
            rs.next();
            assertThat(rs.getInt(1)).isEqualTo(1);
        }
    }

    @AfterEach
    void removeTheRowWithSubjectS() throws SQLException {
        try (var c = dataSource.getConnection(); var st = c.createStatement()) {
            st.executeUpdate("delete from audit_log where subject = 's'");
        }
    }

    @AfterAll
    void ac1NoRowWithSubjectSIsLeftBehind() throws SQLException {
        assertThat(rowsWithSubjectS()).isZero();
    }

    private int rowsWithSubjectS() throws SQLException {
        try (var c = dataSource.getConnection(); var st = c.createStatement();
                var rs = st.executeQuery("select count(*) from audit_log where subject = 's'")) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private List<String> tables() throws SQLException {
        List<String> names = new ArrayList<>();
        try (var c = dataSource.getConnection(); var rs = c.getMetaData().getTables(null, "public", "%", new String[] {"TABLE"})) {
            while (rs.next()) {
                names.add(rs.getString("TABLE_NAME"));
            }
        }
        return names;
    }

    private List<String> appliedScripts() throws SQLException {
        List<String> scripts = new ArrayList<>();
        try (var c = dataSource.getConnection(); var st = c.createStatement();
                var rs = st.executeQuery("select script from flyway_schema_history where success order by installed_rank")) {
            while (rs.next()) {
                scripts.add(rs.getString(1));
            }
        }
        return scripts;
    }
}
