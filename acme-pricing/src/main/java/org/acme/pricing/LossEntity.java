package org.acme.pricing;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import io.quarkus.hibernate.orm.panache.PanacheEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * One loss: an approved claim, as Pricing learns it. The {@code outbox-id} of the message is unique, so a repeated
 * message adds nothing.
 */
@Entity
@Table(name = "loss", uniqueConstraints = @UniqueConstraint(columnNames = "outbox_id"))
public class LossEntity extends PanacheEntity {

    @Column(name = "outbox_id", nullable = false)
    public String outboxId;

    @Column(nullable = false)
    public UUID claimId;

    @Column(nullable = false)
    public String policyNumber;

    @Column(nullable = false)
    public String customerId;

    @Column(nullable = false, precision = 19, scale = 2)
    public BigDecimal amount;

    @Column(nullable = false, length = 3)
    public String currency;

    @Column(nullable = false)
    public Instant approvedAt;

    /**
     * Finds the loss stored for an outbox id.
     *
     * @param outboxId the {@code outbox-id} header of the message
     * @return the loss, or empty when none is stored
     */
    public static Optional<LossEntity> findByOutboxId(String outboxId) {
        return find("outboxId", outboxId).firstResultOptional();
    }

    /**
     * Stores this loss unless a loss is already stored for its outbox id. A transaction-level lock on the outbox id
     * makes the check and the insert atomic: a second delivery of the same message waits for the first to commit,
     * then sees its loss and stores nothing. Must run inside a transaction.
     *
     * @return true when the loss was stored, false when the outbox id was already there
     */
    public boolean insertIfAbsent() {
        getEntityManager().createNativeQuery("select pg_advisory_xact_lock(hashtext(:outboxId))")
                .setParameter("outboxId", outboxId).getSingleResult();
        if (findByOutboxId(outboxId).isPresent()) {
            return false;
        }
        persist();
        return true;
    }
}
