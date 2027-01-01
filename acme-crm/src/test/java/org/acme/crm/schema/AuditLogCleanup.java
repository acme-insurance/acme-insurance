package org.acme.crm.schema;

import org.junit.jupiter.api.AfterEach;

import javax.sql.DataSource;
import java.sql.SQLException;

/**
 * Inserts and removes the audit_log row with subject {@code s} for the Flyway tests.
 */
abstract class AuditLogCleanup {

    abstract DataSource dataSource();

    @AfterEach
    void removeTheRowWithSubjectS() throws SQLException {
        try (var c = dataSource().getConnection(); var st = c.createStatement()) {
            st.executeUpdate("delete from audit_log where subject = 's'");
        }
    }

    void insertRowWithSubjectS() throws SQLException {
        try (var c = dataSource().getConnection(); var st = c.createStatement()) {
            st.executeUpdate("insert into audit_log (id, subject, actor, action, details, recordedAt) "
                    + "values (nextval('audit_log_seq'), 's', 'a', 'x', 'd', now())");
        }
    }

    int rowsWithSubjectS() throws SQLException {
        try (var c = dataSource().getConnection(); var st = c.createStatement();
                var rs = st.executeQuery("select count(*) from audit_log where subject = 's'")) {
            rs.next();
            return rs.getInt(1);
        }
    }
}
