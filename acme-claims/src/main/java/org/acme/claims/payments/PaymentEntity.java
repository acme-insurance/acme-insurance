package org.acme.claims.payments;

import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.PaymentStatus;
import org.acme.api.claims.RejectionReason;

import io.quarkus.hibernate.orm.panache.PanacheEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One payment recorded by the fake Payments. The claim id is unique: a claim is paid once. A payment that the bank
 * rejected is updated when it is paid again.
 */
@Entity
@Table(name = "payment")
public class PaymentEntity extends PanacheEntity {

    @Column(nullable = false, updatable = false, unique = true)
    public UUID claimId;

    @Column(nullable = false, updatable = false, precision = 19, scale = 2)
    public BigDecimal amount;

    @Column(nullable = false, updatable = false, length = 3)
    public String currency;

    @Column(nullable = false)
    public Instant recordedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    public PaymentStatus status;

    @Enumerated(EnumType.STRING)
    @Column(length = 32)
    public RejectionReason rejectionReason;

    @Column(nullable = false)
    public int attempts;

    /**
     * Lists the payments of a claim.
     *
     * @param claimId the claim id
     * @return the payments, empty if there is none
     */
    public static List<PaymentEntity> listByClaimId(UUID claimId) {
        return list("claimId", claimId);
    }

    /**
     * Lists the claims that wait for a corrected IBAN: the claim is {@code APPROVED} and its payment is
     * {@code REJECTED}, lowest claim id first.
     *
     * @param limit the most claim ids to return
     * @return the claim ids, empty if there is none
     */
    public static List<UUID> claimsWithWaitingCorrection(int limit) {
        return getEntityManager().createQuery(
                "select p.claimId from PaymentEntity p, ClaimEntity c where c.id = p.claimId and c.status = :claim "
                        + "and p.status = :payment order by p.claimId", UUID.class)
                .setParameter("claim", ClaimStatus.APPROVED)
                .setParameter("payment", PaymentStatus.REJECTED)
                .setMaxResults(limit)
                .getResultList();
    }
}
