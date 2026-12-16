package org.acme.crm;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

@QuarkusTest
class DecidedClaimRecorderTest {

    private static final Instant DECIDED_AT = Instant.parse("2026-12-01T10:15:30Z");

    @Inject
    DecidedClaimRecorder recorder;

    /**
     * The unique constraint on {@code outbox-id} would throw on a second insert, so a {@code false} result without
     * an exception shows that the explicit check ran first.
     */
    @Test
    void ac1_recordingTheSameOutboxIdAgainReturnsFalseAndStoresNothing() {
        String outboxId = UUID.randomUUID().toString();
        UUID claimId = UUID.randomUUID();
        assertThat(recorder.record(outboxId, "C-8001", claimId, "P-1", InteractionOutcome.APPROVED, DECIDED_AT, null))
                .isTrue();

        boolean[] second = new boolean[1];
        assertThatCode(() -> second[0] = recorder.record(outboxId, "C-8001", claimId, "P-1",
                InteractionOutcome.APPROVED, DECIDED_AT, null)).doesNotThrowAnyException();

        assertThat(second[0]).isFalse();
        List<InteractionEntity> stored = QuarkusTransaction.requiringNew()
                .call(() -> InteractionEntity.listByCustomerId("C-8001"));
        assertThat(stored).hasSize(1);
    }
}
