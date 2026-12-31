package org.acme.crm.schema;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import org.junit.platform.launcher.core.LauncherConfig;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;
import org.junit.platform.engine.discovery.DiscoverySelectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.fail;

@QuarkusTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FlywayMigrationTest extends AuditLogCleanup {

    private static DataSource sharedDataSource;

    @Inject
    DataSource dataSource;

    @Inject
    Flyway flyway;

    @Override
    DataSource dataSource() {
        return dataSource;
    }

    @Test
    void ac1MigrationsFromBothLocationsCreateTheTables() throws SQLException {
        assertThat(tables()).contains("interaction", "retention_task", "hail_offer", "audit_log");
        assertThat(appliedScripts()).anyMatch(s -> s.contains("audit_log"));
        assertThat(appliedScripts()).hasSizeGreaterThanOrEqualTo(2);
    }

    @Test
    void ac2AStartOnMigratedTablesRunsNothingAndKeepsTheRows() throws SQLException {
        insertRowWithSubjectS();
        List<String> before = appliedScripts();

        assertThat(flyway.migrate().migrationsExecuted).isZero();

        assertThat(appliedScripts()).isEqualTo(before);
        try (var c = dataSource.getConnection(); var st = c.createStatement();
                var rs = st.executeQuery("select count(*) from audit_log where subject = 's'")) {
            rs.next();
            assertThat(rs.getInt(1)).isEqualTo(1);
        }
    }

    @Test
    void ac2TheRowIsRemovedAfterATestThatFailsAfterTheInsert() throws SQLException {
        sharedDataSource = dataSource;
        var listener = new SummaryGeneratingListener();
        var config = LauncherConfig.builder()
                .enableLauncherSessionListenerAutoRegistration(false)
                .enableTestExecutionListenerAutoRegistration(false)
                .build();
        var request = LauncherDiscoveryRequestBuilder.request()
                .selectors(DiscoverySelectors.selectClass(InsertThenFail.class))
                .configurationParameter("junit.jupiter.extensions.autodetection.enabled", "false")
                .build();
        LauncherFactory.create(config).execute(request, listener);

        assertThat(listener.getSummary().getTestsFailedCount()).isEqualTo(1);
        assertThat(rowsWithSubjectS()).isZero();
    }

    /**
     * Inserts the row with subject {@code s} and then fails on purpose. Surefire skips nested classes, so only
     * {@link #ac2TheRowIsRemovedAfterATestThatFailsAfterTheInsert()} runs it.
     */
    static class InsertThenFail extends AuditLogCleanup {

        @Override
        DataSource dataSource() {
            return sharedDataSource;
        }

        @Test
        void insertThenFail() throws SQLException {
            insertRowWithSubjectS();
            fail("fails on purpose after the insert");
        }
    }

    @AfterAll
    void ac1NoRowWithSubjectSIsLeftBehind() throws SQLException {
        assertThat(rowsWithSubjectS()).isZero();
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
