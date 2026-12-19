package org.acme.pricing.risk;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.acme.api.pricing.RiskLevel;

import io.quarkus.hibernate.orm.panache.PanacheEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * The risk of a policy assessed after one approved claim. A claim has at most one.
 */
@Entity
@Table(name = "risk", uniqueConstraints = @UniqueConstraint(columnNames = "claim_id"))
public class RiskEntity extends PanacheEntity {

    @Column(name = "claim_id", nullable = false)
    public UUID claimId;

    @Column(nullable = false)
    public String policyNumber;

    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    public RiskLevel level;

    @Column(nullable = false, length = 2000)
    public String rationale;

    @Column(nullable = false)
    public Instant assessedAt;

    /**
     * Tells whether a risk is stored for a claim.
     *
     * @param claimId the claim id
     * @return true when a risk is stored
     */
    public static boolean existsByClaimId(UUID claimId) {
        throw new UnsupportedOperationException();
    }

    /**
     * Finds the latest risk of a policy.
     *
     * @param policyNumber the policy number
     * @return the latest risk, or empty when the policy has none
     */
    public static Optional<RiskEntity> findLatest(String policyNumber) {
        throw new UnsupportedOperationException();
    }

    /**
     * Stores this risk unless a risk is already stored for its claim. Must run inside a transaction.
     *
     * @return true when the risk was stored, false when the claim already had one
     */
    public boolean insertIfAbsent() {
        throw new UnsupportedOperationException();
    }
}
