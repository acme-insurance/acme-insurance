package org.acme.claims;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.signals.Signal;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.Response;
import org.acme.api.claims.AdjusterClaimResponse;
import org.acme.claims.routing.AdjusterQueueConfig;
import org.acme.api.claims.AssessmentFailure;
import org.acme.api.claims.ClaimOutcome;
import org.acme.api.claims.ClaimRegistrationRequest;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.DecisionRequest;
import org.acme.api.claims.DecisionResponse;
import org.acme.api.claims.ProposalResponse;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class PersistentClaimService implements ClaimService {

    private final Signal<ClaimRegistered> registered;
    private final ObjectMapper mapper;
    private final Clock clock;
    private final AdjusterQueueConfig queue;

    public PersistentClaimService(Signal<ClaimRegistered> registered, ObjectMapper mapper, Clock clock,
            AdjusterQueueConfig queue) {
        this.registered = registered;
        this.mapper = mapper;
        this.clock = clock;
        this.queue = queue;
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
            claim.status = request.outcome() == ClaimOutcome.APPROVED ? ClaimStatus.APPROVED : ClaimStatus.REJECTED;
            claim.decisionOutcome = request.outcome();
            claim.decisionAmount = request.amount();
            claim.decisionAdjuster = request.adjuster();
            claim.decisionRationale = request.rationale();
            claim.decidedAt = clock.instant();
            return toResponse(claim);
        });
    }

    private AdjusterClaimResponse toAdjusterResponse(ClaimEntity claim) {
        ProposalResponse proposal = mapper.readValue(claim.proposalJson, ProposalResponse.class);
        String fraudLevel = proposal.fraud() == null ? null : proposal.fraud().level().name();
        String valueTier = proposal.customer() == null ? null : proposal.customer().valueTier().name();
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
