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
import org.acme.api.claims.AuditEntryResponse;
import org.acme.api.claims.ClaimOutcome;
import org.acme.api.claims.ClaimRegistrationRequest;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.DecidedClaimsSummaryResponse;
import org.acme.api.claims.DecisionRequest;
import org.acme.claims.trace.ProposalTrace;
import org.acme.api.claims.IncidentType;
import org.acme.api.claims.DecisionResponse;
import org.acme.api.claims.FraudLevel;
import org.acme.api.claims.PaymentResponse;
import org.acme.api.claims.ProposalResponse;
import org.acme.api.claims.ValueTier;
import org.acme.audit.AuditEntry;
import org.acme.audit.AuditLog;
import org.acme.claims.payments.PaymentService;
import org.acme.identity.CurrentActor;
import org.jboss.logging.Logger;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class PersistentClaimService implements ClaimService {

    private static final Logger LOG = Logger.getLogger(PersistentClaimService.class);

    private final Signal<ClaimRegistered> registered;
    private final ObjectMapper mapper;
    private final Clock clock;
    private final AdjusterQueueConfig queue;
    private final ClaimListConfig list;
    private final DecisionRecorder decisions;
    private final AuditLog auditLog;
    private final PaymentService payments;
    private final CurrentActor actor;

    public PersistentClaimService(Signal<ClaimRegistered> registered, ObjectMapper mapper, Clock clock,
            AdjusterQueueConfig queue, ClaimListConfig list, DecisionRecorder decisions, AuditLog auditLog,
            PaymentService payments, CurrentActor actor) {
        this.registered = registered;
        this.mapper = mapper;
        this.clock = clock;
        this.queue = queue;
        this.list = list;
        this.decisions = decisions;
        this.auditLog = auditLog;
        this.payments = payments;
        this.actor = actor;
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
    public List<ClaimResponse> list(ClaimStatus status, int page) {
        return QuarkusTransaction.requiringNew().call(() -> ClaimEntity.newestFirst(status, page, list.listPageSize())
                .stream().map(this::toResponse).toList());
    }

    @Override
    public List<ClaimResponse> listOf(List<String> policyNumbers, ClaimStatus status, int page) {
        if (policyNumbers.isEmpty()) {
            return List.of();
        }
        return QuarkusTransaction.requiringNew().call(
                () -> ClaimEntity.newestFirstOnPolicies(policyNumbers, status, page, list.listPageSize())
                        .stream().map(this::toResponse).toList());
    }

    @Override
    public DecidedClaimsSummaryResponse summarizeDecided(String garage, IncidentType incidentType, LocalDate from,
            LocalDate to, int page) {
        ClaimEntity.DecidedFilter filter = new ClaimEntity.DecidedFilter(garage, incidentType, from, to);
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity.DecidedTotals totals = ClaimEntity.decidedTotals(filter);
            List<UUID> ids = ClaimEntity.decidedIds(filter, page, list.listPageSize());
            return new DecidedClaimsSummaryResponse(totals.decided(), totals.approved(), totals.rejected(),
                    totals.approvedAmount(), totals.paidAmount(), totals.perFraudLevel(), totals.automatic(),
                    totals.byAdjuster(), totals.withRoutingReasons(), totals.perRoutingReason(), page,
                    ids, ClaimEntity.adjusterDecided(ids));
        });
    }

    @Override
    public List<AdjusterClaimResponse> awaitingAdjuster(int page) {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity.awaitingAdjusterWithoutProposal().forEach(id -> LOG.warnf(
                    "Claim %s awaits an adjuster but has no stored proposal: not in the queue", id));
            return ClaimEntity.awaitingAdjuster(page, queue.adjusterPageSize()).stream()
                    .map(this::toAdjusterResponse).toList();
        });
    }

    @Override
    public List<AuditEntryResponse> auditTrail(UUID id) {
        return QuarkusTransaction.requiringNew().call(() -> {
            if (ClaimEntity.findById(id) == null) {
                throw new NotFoundException();
            }
            String subject = id.toString();
            List<AuditEntry> entries = auditLog.entriesOf(subject);
            Optional<Long> changedId = auditLog.checkChain(subject).fault().map(AuditEntry::id);
            return entries.stream()
                    .map(entry -> new AuditEntryResponse(entry.actor(), entry.action(), entry.details(),
                            entry.recordedAt(), entry.onBehalfOf(), entry.workload(),
                            changedId.filter(changed -> changed == entry.id()).isPresent()))
                    .toList();
        });
    }

    @Override
    public List<PaymentResponse> paymentsOf(UUID id) {
        if (QuarkusTransaction.requiringNew().call(() -> ClaimEntity.findById(id)) == null) {
            throw new NotFoundException();
        }
        return payments.paymentsOf(id).stream()
                .map(payment -> new PaymentResponse(payment.amount(), payment.currency(), payment.recordedAt(),
                        payment.status(), payment.rejectionReason()))
                .toList();
    }

    @Override
    public ClaimResponse decide(UUID id, DecisionRequest request) {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = ClaimEntity.findForDecision(id);
            if (claim == null) {
                throw new NotFoundException();
            }
            boolean failed = claim.status == ClaimStatus.ASSESSMENT_FAILED;
            if (claim.status != ClaimStatus.AWAITING_ADJUSTER && !failed) {
                throw new ClientErrorException("The claim does not await an adjuster", Response.Status.CONFLICT);
            }
            // A failed claim has no stored proposal: the adjuster reads the documents and sets the amount.
            if (request.outcome() == ClaimOutcome.APPROVED && !failed) {
                checkWithinEstimate(claim, request.amount());
            }
            ProposalTrace.linkCurrentSpanTo(claim.proposalTraceparent);
            decisions.record(claim, request.outcome(), request.amount(), adjusterOf(request),
                    request.rationale());
            return toResponse(claim);
        });
    }

    /**
     * With security on, the adjuster is the signed-in person: nobody signs as somebody else (ADR 0019). With
     * security off, the name in the request is kept.
     */
    private String adjusterOf(DecisionRequest request) {
        return actor.person().orElse(request.adjuster());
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

    /**
     * Maps a queued claim. The queue query only returns claims with a stored proposal, or claims whose assessment
     * failed: those have no payable amount and give the failed step as the reason.
     */
    private AdjusterClaimResponse toAdjusterResponse(ClaimEntity claim) {
        if (claim.status == ClaimStatus.ASSESSMENT_FAILED) {
            return new AdjusterClaimResponse(claim.id, null, null, null,
                    List.of("Assessment failed at step " + claim.failureStep));
        }
        ProposalResponse proposal = mapper.readValue(claim.proposalJson, ProposalResponse.class);
        FraudLevel fraudLevel = proposal.fraud() == null ? null : proposal.fraud().level();
        ValueTier valueTier = proposal.customer() == null ? null : proposal.customer().valueTier();
        return new AdjusterClaimResponse(claim.id, proposal.coverage().payableAmount(), fraudLevel,
                valueTier, List.copyOf(claim.routingReasons));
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
        claim.registeredBy = actor.person().orElse(null);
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
                claim.description, List.copyOf(claim.documentIds), claim.status, proposal, failure, decision,
                claim.reserveAmount);
    }
}
