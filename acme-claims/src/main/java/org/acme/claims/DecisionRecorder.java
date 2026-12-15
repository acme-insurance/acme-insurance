package org.acme.claims;

import jakarta.enterprise.context.ApplicationScoped;
import org.acme.api.claims.ClaimApproved;
import org.acme.api.claims.ClaimOutcome;
import org.acme.api.claims.ClaimRejected;
import org.acme.api.claims.ClaimStatus;
import org.acme.audit.AuditLog;
import org.acme.claims.policy.Policy;
import org.acme.claims.policy.PolicyService;
import io.quarkiverse.messaging.outbox.OutboxEmitter;
import org.eclipse.microprofile.reactive.messaging.Channel;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.temporal.ChronoUnit;

/**
 * Stores the decision of a claim, its audit entry and, for an approval, the {@link ClaimApproved} or {@link ClaimRejected} outbox
 * message. It joins the transaction of the caller, so the status, the entry and the message are kept or lost
 * together. The message goes to Kafka after the commit, keyed by the claim id.
 */
@ApplicationScoped
public class DecisionRecorder {

    /**
     * Decision amounts are in euros.
     */
    private static final String APPROVED_CURRENCY = "EUR";

    private record DecisionDetails(ClaimOutcome outcome, BigDecimal amount, String rationale) {
    }

    private final ObjectMapper mapper;
    private final Clock clock;
    private final OutboxEmitter<ClaimApproved> approvals;
    private final OutboxEmitter<ClaimRejected> rejections;
    private final PolicyService policies;
    private final AuditLog auditLog;

    public DecisionRecorder(ObjectMapper mapper, Clock clock,
            @Channel("claim-approved") OutboxEmitter<ClaimApproved> approvals,
            @Channel("claim-rejected") OutboxEmitter<ClaimRejected> rejections, PolicyService policies,
            AuditLog auditLog) {
        this.mapper = mapper;
        this.clock = clock;
        this.approvals = approvals;
        this.rejections = rejections;
        this.policies = policies;
        this.auditLog = auditLog;
    }

    /**
     * Decides a claim. A failure of the audit log, of the policy lookup or of the outbox propagates, so the caller's transaction rolls
     * back.
     *
     * @param claim     the claim, attached to the current transaction
     * @param outcome   the outcome
     * @param amount    the approved amount in euros, {@code null} for a rejection
     * @param adjuster  who decided
     * @param rationale why
     */
    public void record(ClaimEntity claim, ClaimOutcome outcome, BigDecimal amount, String adjuster,
            String rationale) {
        claim.status = outcome == ClaimOutcome.APPROVED ? ClaimStatus.APPROVED : ClaimStatus.REJECTED;
        claim.decisionOutcome = outcome;
        claim.decisionAmount = amount;
        claim.reserveAmount = outcome == ClaimOutcome.APPROVED ? amount : BigDecimal.ZERO.setScale(2);
        claim.decisionAdjuster = adjuster;
        claim.decisionRationale = rationale;
        // PostgreSQL keeps microseconds: truncate so the event carries the stored decision time.
        claim.decidedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
        auditLog.record(claim.id.toString(), adjuster, "decision",
                mapper.writeValueAsString(new DecisionDetails(outcome, amount, rationale)));
        if (outcome == ClaimOutcome.APPROVED) {
            writeApproved(claim);
        } else {
            writeRejected(claim);
        }
    }

    /**
     * Sends {@link ClaimRejected} through the outbox. The event leaves out the adjuster and the rationale.
     */
    private void writeRejected(ClaimEntity claim) {
        String customerId = policies.findPolicy(claim.policyNumber)
                .orElseThrow(() -> new IllegalStateException("No policy for claim " + claim.id)).customerId();
        ClaimRejected event = new ClaimRejected(claim.id, claim.policyNumber, customerId, claim.decidedAt);
        rejections.sendAndAwait(claim.id.toString(), event);
    }

    private void writeApproved(ClaimEntity claim) {
        Policy policy = policies.findPolicy(claim.policyNumber)
                .orElseThrow(() -> new IllegalStateException("No policy for claim " + claim.id));
        ClaimApproved event = new ClaimApproved(claim.id, claim.policyNumber, policy.customerId(),
                claim.decisionAmount, APPROVED_CURRENCY, claim.decidedAt, claim.incidentType, policy.region());
        approvals.sendAndAwait(claim.id.toString(), event);
    }
}
