package org.acme.schema;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class AuditLogMigrationTest {

    @Inject
    DataSource dataSource;

    @Test
    void ac4TheMigrationFromDbMiddlewareCreatesAuditLog() throws SQLException {
        try (var c = dataSource.getConnection(); var st = c.createStatement();
                var rs = st.executeQuery("select count(*) from flyway_schema_history "
                        + "where success and script like '%audit_log%'")) {
            rs.next();
            assertThat(rs.getInt(1)).isEqualTo(1);
        }
    }
}
