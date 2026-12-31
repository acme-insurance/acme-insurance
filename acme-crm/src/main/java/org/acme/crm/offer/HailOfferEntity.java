package org.acme.crm.offer;

import io.quarkus.hibernate.orm.panache.PanacheEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import org.acme.crm.policy.ProductType;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A hail protection offer written after an approved hail claim. There is at most one per claim.
 */
@Entity
@Table(name = "hail_offer")
public class HailOfferEntity extends PanacheEntity {

    @Column(nullable = false, updatable = false, unique = true)
    public UUID claimId;

    @Column(nullable = false, updatable = false)
    public String customerId;

    @Column(nullable = false, updatable = false)
    public String policyNumber;

    /**
     * The offer text, {@code null} while the offer is {@code DEFERRED}.
     */
    @Column(length = 4000)
    public String text;

    /**
     * Why the offer is made this way, {@code null} while the offer is {@code DEFERRED}.
     */
    @Column(length = 4000)
    public String rationale;

    /**
     * The typed facts the offer is written from, kept so a deferred offer can be written later. {@code null} for an
     * offer stored before they were kept.
     */
    @Enumerated(EnumType.STRING)
    public ProductType productType;

    public Integer yearsAsCustomer;

    public Integer monthsBeforeRenewal;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public HailOfferStatus status;

    @Column(nullable = false, updatable = false)
    public Instant createdAt;

    @Column(length = 200)
    public String decidedBy;

    @Column(length = 2000)
    public String decisionReason;

    public Instant decidedAt;

    /**
     * Lists the oldest offers with a status, at most one page.
     *
     * @param status the status
     * @param limit the maximum number of offers
     * @return the offers, empty if there is none
     */
    public static List<HailOfferEntity> listByStatus(HailOfferStatus status, int limit) {
        return find("status = ?1 order by createdAt, id", status).page(0, limit).list();
    }

    /**
     * Lists the offers of a claim.
     *
     * @param claimId the claim id
     * @return the offers, empty if there is none
     */
    public static List<HailOfferEntity> listByClaimId(UUID claimId) {
        return list("claimId", claimId);
    }

    /**
     * Tells whether an offer exists for a claim.
     *
     * @param claimId the claim id
     * @return true if an offer exists
     */
    public static boolean existsByClaimId(UUID claimId) {
        return count("claimId", claimId) > 0;
    }

    /**
     * Gives the facts a deferred offer is written from.
     *
     * @return the facts
     * @throws IllegalStateException when the offer has no facts
     */
    public OfferFacts facts() {
        if (productType == null || yearsAsCustomer == null || monthsBeforeRenewal == null) {
            throw new IllegalStateException("The offer has no facts");
        }
        return new OfferFacts(productType, yearsAsCustomer, monthsBeforeRenewal);
    }
}
