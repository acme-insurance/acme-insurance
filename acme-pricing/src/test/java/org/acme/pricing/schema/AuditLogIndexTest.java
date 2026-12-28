package org.acme.pricing.schema;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.schema.IndexedColumns;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class AuditLogIndexTest {

    @Inject
    DataSource dataSource;

    @Test
    void ac1AuditLogHasAnIndexStartingWithSubject() {
        assertThat(IndexedColumns.firstColumns(dataSource, "audit_log")).contains("subject");
    }
}
