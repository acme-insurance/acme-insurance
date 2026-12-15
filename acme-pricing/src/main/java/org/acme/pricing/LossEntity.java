package org.acme.pricing;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.acme.api.claims.IncidentType;

import io.quarkus.hibernate.orm.panache.PanacheEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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

    @Enumerated(EnumType.STRING)
    public IncidentType incidentType;

    public String region;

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
     * Finds the losses stored for a claim.
     *
     * @param claimId the claim id
     * @return the losses, oldest first, empty when the claim has none
     */
    public static List<LossEntity> findByClaimId(UUID claimId) {
        return list("claimId = ?1 order by id", claimId);
    }

    /**
     * Stores this loss unless a loss is already stored for its outbox id. The insert itself is conflict-safe
     * ({@code on conflict do nothing}), so two deliveries of the same message never raise a constraint violation,
     * whatever their timing. Must run inside a transaction.
     *
     * <p>
     * The id comes from the entity sequence directly. This is safe with Hibernate's pooled ids: a value taken here is
     * never inside a range Hibernate hands out later.
     *
     * @return true when the loss was stored, false when the outbox id was already there
     */
    public boolean insertIfAbsent() {
        int inserted = getEntityManager().createNativeQuery("""
                insert into loss (id, outbox_id, claimid, policynumber, customerid, amount, currency, approvedat)
                values (nextval('loss_seq'), :outboxId, :claimId, :policyNumber, :customerId, :amount, :currency,
                        :approvedAt)
                on conflict (outbox_id) do nothing""")
                .setParameter("outboxId", outboxId)
                .setParameter("claimId", claimId)
                .setParameter("policyNumber", policyNumber)
                .setParameter("customerId", customerId)
                .setParameter("amount", amount)
                .setParameter("currency", currency)
                .setParameter("approvedAt", approvedAt)
                .executeUpdate();
        return inserted > 0;
    }
}
