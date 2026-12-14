package org.acme.pricing;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

@QuarkusTest
class LossEntityTest {

    @Inject
    Losses losses;

    @BeforeEach
    void clean() {
        losses.clear();
    }

    @Test
    @Transactional
    void returnsAnEmptyOptionalWhenNoLossHasTheOutboxId() {
        assertThat(LossEntity.findByOutboxId("outbox-missing")).isEmpty();
    }

    @Test
    @Transactional
    void returnsTheLossStoredForTheOutboxId() {
        LossEntity loss = new LossEntity();
        loss.outboxId = "outbox-stored";
        loss.claimId = UUID.randomUUID();
        loss.policyNumber = "CAR-2024-0042";
        loss.customerId = "CUST-1001";
        loss.amount = new BigDecimal("4800.00");
        loss.currency = "EUR";
        loss.approvedAt = Instant.parse("2026-12-10T10:15:30Z");
        loss.persist();

        assertThat(LossEntity.findByOutboxId("outbox-stored")).hasValueSatisfying(
                found -> assertThat(found.claimId).isEqualTo(loss.claimId));
    }
}
