package org.acme.audit;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class AuditPersonOffTest {

    @Inject
    AuditLog auditLog;

    @Test
    void ac2EntryHasNoPersonAndHoldsTheWorkload() {
        String subject = "claim-" + UUID.randomUUID();

        auditLog.record(subject, "FraudAgent", "fraud", "{}");

        assertThat(auditLog.entriesOf(subject)).singleElement().satisfies(entry -> {
            assertThat(entry.onBehalfOf()).isNull();
            assertThat(entry.workload()).isEqualTo("acme-middleware");
        });
    }

    @Test
    void ac4EntriesStoredBeforeTheMigrationAndNewOnesHaveNoFault() {
        String subject = "claim-" + UUID.randomUUID();
        String first = QuarkusTransaction.requiringNew().call(() -> legacy(subject, "fraud", null));
        QuarkusTransaction.requiringNew().run(() -> legacy(subject, "decision", first));
        auditLog.record(subject, "FraudAgent", "closing", "{}");

        AuditChainCheck check = auditLog.checkChain(subject);

        assertThat(check.fault()).isEmpty();
        assertThat(check.unchecked()).isEmpty();
        assertThat(auditLog.entriesOf(subject)).hasSize(3);
    }

    /**
     * Stores a row as it was before the migration, with the hash of that time.
     */
    private static String legacy(String subject, String action, String previousHash) {
        AuditEntryEntity row = new AuditEntryEntity();
        row.subject = subject;
        row.actor = "FraudAgent";
        row.action = action;
        row.details = "{}";
        row.recordedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        row.hash = legacyHash(row, previousHash);
        row.persist();
        return row.hash;
    }

    private static String legacyHash(AuditEntryEntity row, String previousHash) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (String field : new String[] { row.subject, row.actor, row.action, row.details,
                    row.recordedAt.getEpochSecond() + "." + row.recordedAt.getNano(),
                    previousHash == null ? "" : previousHash }) {
                byte[] bytes = field.getBytes(StandardCharsets.UTF_8);
                digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
                digest.update(bytes);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
