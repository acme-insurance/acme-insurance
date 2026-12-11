package org.acme.claims;

import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.OptimisticLockException;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.CoverageStep;
import org.acme.api.claims.CustomerStep;
import org.acme.api.claims.FraudStep;
import org.acme.api.claims.DamageStep;
import org.acme.api.claims.EstimateStep;
import org.acme.api.claims.IncidentType;
import org.acme.api.claims.ProposalResponse;
import org.acme.claims.coverage.CoverageChecker;
import org.acme.claims.coverage.CoverageResult;
import org.acme.claims.damage.DamageAssessment;
import org.acme.claims.damage.DamageAssessor;
import org.acme.claims.customerview.CustomerView;
import org.acme.claims.customerview.CustomerViewer;
import org.acme.claims.documents.Document;
import org.acme.claims.documents.DocumentService;
import org.acme.claims.estimate.EstimateExtractor;
import org.acme.claims.estimate.ExtractedEstimate;
import org.acme.claims.fraud.FraudAssessment;
import org.acme.claims.fraud.FraudCase;
import org.acme.claims.fraud.FraudCaseBuilder;
import org.acme.api.claims.FraudLevel;
import org.acme.claims.fraud.FraudScorer;
import org.acme.claims.policy.Policy;
import org.acme.claims.policy.PolicyService;
import org.acme.claims.routing.ClaimRouter;
import org.acme.claims.routing.RoutingDecision;
import org.jboss.logging.Logger;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Assesses a registered claim without a person: reads the documents, extracts the estimate, assesses the photos,
 * checks the coverage, scores the fraud risk, describes the customer and stores the result as a proposal. Plain code that calls the agent interfaces, so the order
 * of the steps is deterministic.
 */
@ApplicationScoped
public class ClaimAssessor {

    private static final Logger LOG = Logger.getLogger(ClaimAssessor.class);

    private static final String STEP_DOCUMENTS = "documents";
    private static final String STEP_ESTIMATE = "estimate";
    private static final String STEP_DAMAGE = "damage";
    private static final String STEP_COVERAGE = "coverage";
    private static final String STEP_FRAUD = "fraud";
    private static final String STEP_CUSTOMER = "customer";
    private static final String STEP_PROPOSAL = "proposal";

    private static final Map<String, String> REASONS = Map.of(
            STEP_DOCUMENTS, "The documents could not be read",
            STEP_ESTIMATE, "The estimate could not be extracted",
            STEP_DAMAGE, "The photos could not be assessed",
            STEP_COVERAGE, "The coverage could not be checked",
            STEP_FRAUD, "The fraud score could not be computed",
            STEP_CUSTOMER, "The customer view could not be built");

    private record Snapshot(UUID id, String policyNumber, LocalDate incidentDate, IncidentType incidentType,
            String description, List<String> documentIds) {
    }

    private record Proposed(ProposalResponse response, FraudLevel fraudLevel) {
    }

    private static final class StepFailure extends Exception {
        private final String step;

        StepFailure(String step, String reason) {
            super(reason);
            this.step = step;
        }
    }

    private final DocumentService documents;
    private final PolicyService policies;
    private final EstimateExtractor extractor;
    private final DamageAssessor damageAssessor;
    private final CoverageChecker coverageChecker;
    private final FraudScorer fraudScorer;
    private final CustomerViewer customerViewer;
    private final ClaimRouter router;
    private final ObjectMapper mapper;
    private final Clock clock;

    public ClaimAssessor(DocumentService documents, PolicyService policies, EstimateExtractor extractor,
            DamageAssessor damageAssessor, CoverageChecker coverageChecker, FraudScorer fraudScorer,
            CustomerViewer customerViewer, ClaimRouter router, ObjectMapper mapper,
            Clock clock) {
        this.documents = documents;
        this.policies = policies;
        this.extractor = extractor;
        this.damageAssessor = damageAssessor;
        this.coverageChecker = coverageChecker;
        this.fraudScorer = fraudScorer;
        this.customerViewer = customerViewer;
        this.router = router;
        this.mapper = mapper;
        this.clock = clock;
    }

    /**
     * Assesses a claim: {@code REGISTERED} to {@code ASSESSING}, then, once the proposal is built and routed,
     * to {@code AWAITING_ADJUSTER}, {@code READY_FOR_AUTO_DECISION} or {@code ASSESSMENT_FAILED}. Does nothing when the claim is unknown or already taken.
     *
     * @param claimId the id of the claim
     */
    public void assess(UUID claimId) {
        Snapshot claim;
        try {
            claim = QuarkusTransaction.requiringNew().call(() -> start(claimId));
        } catch (RuntimeException e) {
            if (isLockFailure(e)) {
                LOG.infof("Claim %s was taken by another assessment", claimId);
                return;
            }
            throw e;
        }
        if (claim == null) {
            return;
        }
        try {
            Proposed proposed = propose(claim);
            ProposalResponse proposal = proposed.response();
            String json = mapper.writeValueAsString(proposal);
            RoutingDecision routing = router.route(proposal);
            ClaimStatus status = routing.toAdjuster() ? ClaimStatus.AWAITING_ADJUSTER
                    : ClaimStatus.READY_FOR_AUTO_DECISION;
            QuarkusTransaction.requiringNew().run(() -> finish(claimId, status, json, routing.reasons(), null, null,
                    proposal.estimate().garageName(), proposed.fraudLevel()));
            LOG.infof("Claim %s proposed and routed to %s", claimId, status);
        } catch (StepFailure failure) {
            fail(claimId, failure);
        } catch (Exception e) {
            LOG.errorf("Claim %s assessment failed unexpectedly: %s", claimId, e.getClass().getName());
            fail(claimId, new StepFailure(STEP_PROPOSAL, "The proposal could not be built"));
        }
    }

    private static boolean isLockFailure(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof OptimisticLockException) {
                return true;
            }
        }
        return false;
    }

    private static void fail(UUID claimId, StepFailure failure) {
        QuarkusTransaction.requiringNew().run(() -> finish(claimId, ClaimStatus.ASSESSMENT_FAILED, null,
                List.of(), failure.step, failure.getMessage(), null, null));
        LOG.warnf("Claim %s assessment failed at step %s", claimId, failure.step);
    }

    private Snapshot start(UUID claimId) {
        ClaimEntity claim = ClaimEntity.findById(claimId);
        if (claim == null || claim.status != ClaimStatus.REGISTERED) {
            return null;
        }
        claim.status = ClaimStatus.ASSESSING;
        claim.assessingSince = clock.instant();
        return new Snapshot(claim.id, claim.policyNumber, claim.incidentDate, claim.incidentType, claim.description,
                List.copyOf(claim.documentIds));
    }

    private static void finish(UUID claimId, ClaimStatus status, String proposalJson,
            List<String> routingReasons, String step, String reason, String garageName, FraudLevel fraudLevel) {
        ClaimEntity claim = ClaimEntity.findById(claimId);
        claim.status = status;
        claim.proposalJson = proposalJson;
        claim.routingReasons = new ArrayList<>(routingReasons);
        claim.failureStep = step;
        claim.failureReason = reason;
        claim.garageName = garageName;
        claim.fraudLevel = fraudLevel;
    }

    private Proposed propose(Snapshot claim) throws StepFailure {
        List<Document> estimates = new ArrayList<>();
        List<Document> photos = new ArrayList<>();
        for (String id : claim.documentIds()) {
            Document document = run(STEP_DOCUMENTS, () -> documents.find(id))
                    .orElseThrow(() -> new StepFailure(STEP_DOCUMENTS, "Unknown document: " + id));
            (document.contentType().startsWith("image/") ? photos : estimates).add(document);
        }
        if (estimates.isEmpty()) {
            throw new StepFailure(STEP_ESTIMATE, "The claim has no estimate document");
        }
        if (photos.isEmpty()) {
            throw new StepFailure(STEP_DAMAGE, "The claim has no photo");
        }
        ExtractedEstimate estimate = run(STEP_ESTIMATE, () -> extractor.extract(claim.id(), estimates.getFirst().text()));
        DamageAssessment damage = run(STEP_DAMAGE, () -> damageAssessor.assess(claim.description(), photos));
        Policy policy = policies.findPolicy(claim.policyNumber())
                .orElseThrow(() -> new StepFailure(STEP_COVERAGE, "Unknown policy: " + claim.policyNumber()));
        CoverageResult coverage = run(STEP_COVERAGE, () -> coverageChecker.check(policy, claim.incidentDate(),
                claim.incidentType(), estimate.total()));
        int previousClaims = run(STEP_FRAUD, () -> QuarkusTransaction.requiringNew().call(() ->
                ClaimEntity.countEarlierOnPolicies(claim.id(), policies.policiesOf(policy.customerId()).stream()
                        .map(Policy::number).toList())));
        int suspiciousAtGarage = run(STEP_FRAUD, () -> QuarkusTransaction.requiringNew().call(() ->
                ClaimEntity.countSuspiciousAtGarage(claim.id(), estimate.garageName())));
        FraudCase fraudCase = FraudCaseBuilder.build(claim.incidentType(), claim.incidentDate(), policy, damage,
                estimate, previousClaims, suspiciousAtGarage);
        FraudAssessment fraud = run(STEP_FRAUD, () -> fraudScorer.score(fraudCase));
        CustomerView customer = run(STEP_CUSTOMER, () -> customerViewer.describe(policy.customerId()))
                .orElseThrow(() -> new StepFailure(STEP_CUSTOMER, REASONS.get(STEP_CUSTOMER)));
        ProposalResponse response = new ProposalResponse(toStep(estimate), toStep(damage),
                new CoverageStep(coverage.covered(), coverage.payableAmount(), coverage.deductible(),
                        coverage.rationale()), toStep(fraud), toStep(customer));
        return new Proposed(response, fraud.level());
    }

    private interface Step<T> {
        T run();
    }

    /**
     * Runs one step. Any runtime failure of an agent or of the checker fails the assessment, so it is caught here.
     * The claim gets a fixed reason for the step, because the exception message can echo the prompt or the model
     * output. The exception class is logged, never its message.
     */
    private static <T> T run(String step, Step<T> action) throws StepFailure {
        try {
            return action.run();
        } catch (RuntimeException e) {
            LOG.warnf("Step %s failed: %s", step, e.getClass().getName());
            throw new StepFailure(step, REASONS.get(step));
        }
    }

    private static EstimateStep toStep(ExtractedEstimate estimate) {
        List<EstimateStep.LineItem> items = estimate.lineItems().stream()
                .map(item -> new EstimateStep.LineItem(item.description(), item.amount())).toList();
        String rationale = "Extracted " + items.size() + " line items from the garage estimate, total "
                + estimate.total() + " " + estimate.currency() + ", "
                + (estimate.consistent() ? "consistent" : "not consistent") + " with the sum of the lines.";
        return new EstimateStep(estimate.garageName(), estimate.vehiclePlate(), items, estimate.total(),
                estimate.currency(), estimate.consistent(), rationale);
    }

    private static DamageStep toStep(DamageAssessment damage) {
        return new DamageStep(String.valueOf(damage.damageType()), String.valueOf(damage.severity()),
                damage.affectedParts(), damage.consistentWithDescription(), damage.rationale(),
                damage.descriptionSteersModel());
    }

    private static FraudStep toStep(FraudAssessment fraud) {
        return new FraudStep(fraud.level(), fraud.signals(), fraud.rationale());
    }

    private static CustomerStep toStep(CustomerView customer) {
        return new CustomerStep(customer.productsHeld().stream().map(String::valueOf).toList(),
                customer.tenureYears(), customer.valueTier(),
                customer.retentionRisk(), customer.summary());
    }
}
