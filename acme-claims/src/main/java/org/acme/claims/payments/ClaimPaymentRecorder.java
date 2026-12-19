package org.acme.claims.payments;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.PaymentStatus;
import org.acme.api.claims.RejectionReason;
import org.acme.audit.AuditLog;
import org.acme.claims.ClaimEntity;
import org.jboss.logging.Logger;
import tools.jackson.databind.ObjectMapper;

import java.util.Comparator;
import java.util.Optional;
import java.util.UUID;

/**
 * Records the bank's answer on the claim. A rejection is a compensation written by developers: the claim goes back to
 * waiting for its payment ({@code PAYMENT_REJECTED}). The decision and the amount of the claim do not change.
 */
@ApplicationScoped
public class ClaimPaymentRecorder {

    /**
     * The audit action of a status change.
     */
    static final String STATUS_CHANGE = "status-change";

    private static final String ACTOR = "payments";
    private static final Logger LOG = Logger.getLogger(ClaimPaymentRecorder.class);

    private record StatusChange(ClaimStatus from, ClaimStatus to, RejectionReason reason) {
    }

    private final PaymentService payments;
    private final AuditLog auditLog;
    private final ObjectMapper mapper;

    public ClaimPaymentRecorder(PaymentService payments, AuditLog auditLog, ObjectMapper mapper) {
        this.payments = payments;
        this.auditLog = auditLog;
        this.mapper = mapper;
    }

    /**
     * Sets the claim to {@code PAID} or {@code PAYMENT_REJECTED} after the last answer of the bank, and records the
     * change in the audit log. Does nothing when the claim is unknown, is not {@code APPROVED}, or has no payment: the
     * answer was already recorded, or there is nothing to record.
     *
     * @param claimId the claim that was paid
     * @return the status that was just set, empty when nothing was recorded
     */
    @Transactional
    public Optional<ClaimStatus> record(UUID claimId) {
        ClaimEntity claim = ClaimEntity.findById(claimId);
        if (claim == null || claim.status != ClaimStatus.APPROVED) {
            LOG.debugf("No payment answer to record on claim %s", claimId);
            return Optional.empty();
        }
        Payment last = payments.paymentsOf(claimId).stream().max(Comparator.comparing(Payment::recordedAt)).orElse(null);
        if (last == null) {
            LOG.debugf("No payment to record on approved claim %s", claimId);
            return Optional.empty();
        }
        ClaimStatus from = claim.status;
        claim.status = last.status() == PaymentStatus.PAID ? ClaimStatus.PAID : ClaimStatus.PAYMENT_REJECTED;
        auditLog.record(claimId.toString(), ACTOR, STATUS_CHANGE,
                mapper.writeValueAsString(new StatusChange(from, claim.status, last.rejectionReason())));
        return Optional.of(claim.status);
    }

    /**
     * Tells whether a claim is {@code APPROVED}, which is the status of a claim whose corrected IBAN was accepted and
     * whose payment is due again.
     *
     * @param claimId the claim
     * @return true when the claim exists and is {@code APPROVED}
     */
    @Transactional
    public boolean isApproved(UUID claimId) {
        ClaimEntity claim = ClaimEntity.findById(claimId);
        return claim != null && claim.status == ClaimStatus.APPROVED;
    }
}
