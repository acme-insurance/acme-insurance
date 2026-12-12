package org.acme.claims;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.signals.Signal;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.Response;
import org.acme.api.claims.AdjusterClaimResponse;
import org.acme.api.claims.AssessmentFailure;
import org.acme.api.claims.ClaimApproved;
import org.acme.api.claims.ClaimOutcome;
import org.acme.api.claims.ClaimRegistrationRequest;
import org.acme.api.claims.ClaimRejected;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.DecisionRequest;
import org.acme.api.claims.DecisionResponse;
import org.acme.api.claims.FraudLevel;
import org.acme.api.claims.ProposalResponse;
import org.acme.api.claims.ValueTier;
import org.acme.audit.AuditLog;
import org.acme.claims.policy.PolicyService;
import org.acme.outbox.Outbox;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class PersistentClaimService implements ClaimService {

    /**
     * Decision amounts are in euros.
     */
    private static final String APPROVED_CURRENCY = "EUR";

    private final Signal<ClaimRegistered> registered;
    private final ObjectMapper mapper;
    private final Clock clock;
    private final AdjusterQueueConfig queue;
    private final Outbox outbox;
    private final PolicyService policies;
    private final AuditLog auditLog;

    public PersistentClaimService(Signal<ClaimRegistered> registered, ObjectMapper mapper, Clock clock,
            AdjusterQueueConfig queue, Outbox outbox, PolicyService policies, AuditLog auditLog) {
        this.registered = registered;
        this.mapper = mapper;
        this.clock = clock;
        this.queue = queue;
        this.outbox = outbox;
        this.policies = policies;
        this.auditLog = auditLog;
    }

    /**
     * Stores the claim, then emits {@link ClaimRegistered} once the transaction is committed. The assessment runs
     * on the receiver's virtual thread, so this method does not wait for it.
     */
    @Override
    public ClaimResponse register(ClaimRegistrationRequest request) {
        ClaimResponse created = QuarkusTransaction.requiringNew().call(() -> store(request));
        registered.publish(new ClaimRegistered(created.id()));
        return created;
    }

    @Override
    public Optional<ClaimResponse> find(UUID id) {
        return QuarkusTransaction.requiringNew().call(
                () -> Optional.ofNullable(ClaimEntity.<ClaimEntity>findById(id)).map(this::toResponse));
    }

    @Override
    public List<AdjusterClaimResponse> awaitingAdjuster(int page) {
        return QuarkusTransaction.requiringNew().call(() -> ClaimEntity.awaitingAdjuster(page, queue.adjusterPageSize()).stream()
                .map(this::toAdjusterResponse).toList());
    }

    @Override
    public ClaimResponse decide(UUID id, DecisionRequest request) {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = ClaimEntity.findForDecision(id);
            if (claim == null) {
                throw new NotFoundException();
            }
            if (claim.status != ClaimStatus.AWAITING_ADJUSTER) {
                throw new ClientErrorException("The claim does not await an adjuster", Response.Status.CONFLICT);
            }
            if (request.outcome() == ClaimOutcome.APPROVED) {
                checkWithinEstimate(claim, request.amount());
            }
            claim.status = request.outcome() == ClaimOutcome.APPROVED ? ClaimStatus.APPROVED : ClaimStatus.REJECTED;
            claim.decisionOutcome = request.outcome();
            claim.decisionAmount = request.amount();
            claim.decisionAdjuster = request.adjuster();
            claim.decisionRationale = request.rationale();
            // PostgreSQL keeps microseconds: truncate so the event carries the stored decision time.
            claim.decidedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
            auditDecision(claim, request);
            if (request.outcome() == ClaimOutcome.APPROVED) {
                writeApproved(claim);
            } else {
                writeRejected(claim);
            }
            return toResponse(claim);
        });
    }

    /**
     * Refuses an approval above the estimate total of the stored proposal. The estimate, not the payable amount,
     * is the limit, so a goodwill payment stays possible when coverage is denied.
     */
    private void checkWithinEstimate(ClaimEntity claim, BigDecimal amount) {
        ProposalResponse proposal = claim.proposalJson == null ? null
                : mapper.readValue(claim.proposalJson, ProposalResponse.class);
        if (proposal == null || proposal.estimate() == null || proposal.estimate().total() == null) {
            throw new ClientErrorException("The claim has no estimate to check the amount against",
                    Response.Status.CONFLICT);
        }
        if (amount.compareTo(proposal.estimate().total()) > 0) {
            throw new BadRequestException("The amount is above the estimate total");
        }
    }

    private record DecisionDetails(ClaimOutcome outcome, BigDecimal amount, String rationale) {
    }

    /**
     * Records the decision in the transaction of the decision, so the entry, the status and the outbox row are
     * kept or lost together.
     */
    private void auditDecision(ClaimEntity claim, DecisionRequest request) {
        auditLog.record(claim.id.toString(), request.adjuster(), "decision", mapper.writeValueAsString(
                new DecisionDetails(request.outcome(), request.amount(), request.rationale())));
    }

    /**
     * Writes {@link ClaimApproved} to the outbox in the transaction of the decision. A failure rolls the decision
     * back.
     */
    private void writeApproved(ClaimEntity claim) {
        ClaimApproved event = new ClaimApproved(claim.id, claim.policyNumber, customerIdOf(claim), claim.decisionAmount,
                APPROVED_CURRENCY, claim.decidedAt);
        outbox.add(ClaimApproved.class.getSimpleName(), mapper.writeValueAsString(event));
    }

    /**
     * Writes {@link ClaimRejected} to the outbox in the transaction of the decision. A failure rolls the decision
     * back. The event leaves out the adjuster and the rationale.
     */
    private void writeRejected(ClaimEntity claim) {
        ClaimRejected event = new ClaimRejected(claim.id, claim.policyNumber, customerIdOf(claim), claim.decidedAt);
        outbox.add(ClaimRejected.class.getSimpleName(), mapper.writeValueAsString(event));
    }

    private String customerIdOf(ClaimEntity claim) {
        return policies.findPolicy(claim.policyNumber)
                .orElseThrow(() -> new IllegalStateException("No policy for claim " + claim.id)).customerId();
    }

    private AdjusterClaimResponse toAdjusterResponse(ClaimEntity claim) {
        ProposalResponse proposal = mapper.readValue(claim.proposalJson, ProposalResponse.class);
        FraudLevel fraudLevel = proposal.fraud() == null ? null : proposal.fraud().level();
        ValueTier valueTier = proposal.customer() == null ? null : proposal.customer().valueTier();
        return new AdjusterClaimResponse(claim.id, proposal.coverage().payableAmount(), fraudLevel, valueTier,
                List.copyOf(claim.routingReasons));
    }

    private ClaimResponse store(ClaimRegistrationRequest request) {
        ClaimEntity claim = new ClaimEntity();
        claim.policyNumber = request.policyNumber();
        claim.registeredAt = clock.instant();
        claim.incidentDate = request.incidentDate();
        claim.incidentType = request.incidentType();
        claim.description = request.description();
        claim.documentIds = new ArrayList<>(request.documentIds());
        claim.status = ClaimStatus.REGISTERED;
        claim.persist();
        return toResponse(claim);
    }

    private ClaimResponse toResponse(ClaimEntity claim) {
        ProposalResponse proposal = claim.proposalJson == null ? null
                : mapper.readValue(claim.proposalJson, ProposalResponse.class);
        AssessmentFailure failure = claim.failureStep == null ? null
                : new AssessmentFailure(claim.failureStep, claim.failureReason);
        DecisionResponse decision = claim.decisionOutcome == null ? null
                : new DecisionResponse(claim.decisionOutcome, claim.decisionAmount, claim.decisionAdjuster,
                        claim.decisionRationale, claim.decidedAt);
        return new ClaimResponse(claim.id, claim.policyNumber, claim.incidentDate, claim.incidentType,
                claim.description, List.copyOf(claim.documentIds), claim.status, proposal, failure, decision);
    }
}
