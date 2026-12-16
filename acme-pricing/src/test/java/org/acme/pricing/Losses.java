package org.acme.pricing;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.acme.api.claims.IncidentType;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

/**
 * Reads and clears the stored losses in a transaction, for tests that poll from their own thread.
 */
@ApplicationScoped
class Losses {

    @Transactional
    void clear() {
        LossEntity.deleteAll();
    }

    @Transactional
    List<LossEntity> all() {
        return LossEntity.listAll();
    }

    @Transactional
    boolean hasOutboxId(String outboxId) {
        return LossEntity.findByOutboxId(outboxId).isPresent();
    }

    @Transactional
    long countByOutboxId(String outboxId) {
        return LossEntity.count("outboxId", outboxId);
    }

    @Transactional
    boolean insertIfAbsent(String outboxId, UUID claimId) {
        LossEntity loss = new LossEntity();
        loss.outboxId = outboxId;
        loss.claimId = claimId;
        loss.policyNumber = "CAR-2024-0042";
        loss.customerId = "CUST-1001";
        loss.amount = new BigDecimal("4800.00");
        loss.currency = "EUR";
        loss.approvedAt = Instant.parse("2026-12-10T10:15:30Z");
        return loss.insertIfAbsent();
    }

    @Transactional
    void insertLoss(String outboxId, String region, IncidentType incidentType, String amount, Instant approvedAt) {
        insertLoss(outboxId, region, incidentType, amount, "EUR", approvedAt);
    }

    @Transactional
    void insertLoss(String outboxId, String region, IncidentType incidentType, String amount, String currency,
            Instant approvedAt) {
        LossEntity loss = new LossEntity();
        loss.outboxId = outboxId;
        loss.claimId = UUID.randomUUID();
        loss.policyNumber = "CAR-2024-0042";
        loss.customerId = "CUST-1001";
        loss.amount = new BigDecimal(amount);
        loss.currency = currency;
        loss.approvedAt = approvedAt;
        loss.incidentType = incidentType;
        loss.region = region;
        loss.persist();
    }
}
