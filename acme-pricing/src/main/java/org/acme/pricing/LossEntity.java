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
}
