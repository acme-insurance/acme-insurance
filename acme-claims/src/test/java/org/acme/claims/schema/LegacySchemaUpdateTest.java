package org.acme.claims.schema;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.audit.AuditEntryEntity;
import org.acme.claims.ClaimEntity;
import org.acme.api.claims.ClaimStatus;
import org.acme.schema.IndexedColumns;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@TestProfile(LegacySchemaProfile.class)
class LegacySchemaUpdateTest {

    @Inject
    DataSource dataSource;

    @Test
    void ac3UpdateAddsBothIndexesAndKeepsTheRows() {
        assertThat(IndexedColumns.firstColumns(dataSource, "audit_log")).contains("subject");
        assertThat(IndexedColumns.firstColumns(dataSource, "claim")).contains("status");

        assertThat(AuditEntryEntity.listBySubject("claim-legacy")).singleElement()
                .satisfies(row -> assertThat(row.details).isEqualTo("{\"legacy\":true}"));
        assertThat(ClaimEntity.<ClaimEntity>findById(java.util.UUID.fromString("00000000-0000-0000-0000-000000000001")))
                .satisfies(claim -> {
                    assertThat(claim.status).isEqualTo(ClaimStatus.REGISTERED);
                    assertThat(claim.description).isEqualTo("Legacy claim");
                });
    }
}
