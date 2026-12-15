package org.acme.crm;

import io.quarkus.hibernate.orm.panache.PanacheEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One interaction of a customer with Acme. For now, an interaction is a decided claim.
 */
@Entity
@Table(name = "interaction")
public class InteractionEntity extends PanacheEntity {

    @Column(nullable = false, updatable = false, unique = true)
    public String outboxId;

    @Column(nullable = false, updatable = false)
    public String customerId;

    @Column(nullable = false, updatable = false)
    public UUID claimId;

    @Column(nullable = false, updatable = false)
    public String policyNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    public InteractionOutcome outcome;

    @Column(nullable = false, updatable = false)
    public Instant decidedAt;

    /**
     * Lists the interactions of a customer.
     *
     * @param customerId the customer id
     * @return the interactions, empty if there is none
     */
    public static List<InteractionEntity> listByCustomerId(String customerId) {
        return list("customerId", customerId);
    }

    /**
     * Lists the interactions of a claim.
     *
     * @param claimId the claim id
     * @return the interactions, empty if there is none
     */
    public static List<InteractionEntity> listByClaimId(UUID claimId) {
        return list("claimId", claimId);
    }

    /**
     * Tells whether a message with this outbox id was already stored.
     *
     * @param outboxId the value of the {@code outbox-id} header
     * @return true if an interaction with this outbox id exists
     */
    public static boolean existsByOutboxId(String outboxId) {
        return count("outboxId", outboxId) > 0;
    }
}
