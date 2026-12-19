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
        return count("claimId", claimId) > 0;
    }

    /**
     * Finds the latest risk of a policy.
     *
     * @param policyNumber the policy number
     * @return the latest risk, or empty when the policy has none
     */
    public static Optional<RiskEntity> findLatest(String policyNumber) {
        return find("policyNumber = ?1 order by assessedAt desc, id desc", policyNumber).firstResultOptional();
    }

    /**
     * Stores this risk unless a risk is already stored for its claim. The insert is conflict-safe, so two deliveries
     * of the same message never raise a constraint violation. Must run inside a transaction.
     *
     * @return true when the risk was stored, false when the claim already had one
     */
    public boolean insertIfAbsent() {
        int inserted = getEntityManager().createNativeQuery("""
                insert into risk (id, claim_id, policynumber, level, rationale, assessedat)
                values (nextval('risk_seq'), :claimId, :policyNumber, :level, :rationale, :assessedAt)
                on conflict (claim_id) do nothing""")
                .setParameter("claimId", claimId)
                .setParameter("policyNumber", policyNumber)
                .setParameter("level", level.name())
                .setParameter("rationale", rationale)
                .setParameter("assessedAt", assessedAt)
                .executeUpdate();
        return inserted > 0;
    }
}
