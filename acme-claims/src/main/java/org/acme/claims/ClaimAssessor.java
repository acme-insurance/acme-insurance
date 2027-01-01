package org.acme.claims;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.OptimisticLockException;
import org.acme.api.claims.ClaimOutcome;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.CoverageStep;
import org.acme.api.claims.IncidentType;
import org.acme.api.claims.ProposalResponse;
import org.acme.agentcall.ModelErrors;
import org.acme.agentusage.AgentUsageReport;
import org.acme.audit.AuditLog;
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
import org.acme.claims.fraud.FraudAgent;
import org.acme.claims.policy.Policy;
import org.acme.claims.policy.PolicyConfig;
import org.acme.claims.policy.PolicyFreshness;
import org.acme.claims.policy.PolicyService;
import org.acme.claims.policy.PolicySource;
import org.acme.claims.trace.ProposalTrace;
import org.acme.claims.routing.ClaimRouter;
import org.acme.claims.routing.RoutingConfig;
import org.acme.claims.routing.RoutingDecision;
import org.acme.identity.CurrentActor;
import org.jboss.logging.Logger;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Semaphore;

/**
 * Assesses a registered claim without a person: reads the documents, extracts the estimate, assesses the photos,
 * checks the coverage, scores the fraud risk, describes the customer and stores the result as a proposal. Plain code that calls the agent interfaces, so the order
 * of the steps is deterministic.
 */
@ApplicationScoped
public class ClaimAssessor {

    private static final Logger LOG = Logger.getLogger(ClaimAssessor.class);

    /**
     * The adjuster stored on a decision taken by code.
     */
    static final String AUTOMATIC = "automatic";

    private record Snapshot(UUID id, String policyNumber, LocalDate incidentDate, IncidentType incidentType,
            String description, List<String> documentIds, String registeredBy) {
    }

    private record Proposed(ProposalResponse response, FraudLevel fraudLevel) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private record CoverageDetails(boolean covered, BigDecimal payableAmount, BigDecimal deductible,
            String rationale, Instant policyCommitTime) {
    }

    private record DamageInput(String description, List<DocumentKey> photos) {
        static DamageInput of(String description, List<Document> photos) {
            return new DamageInput(description, photos.stream().map(DocumentKey::of).toList());
        }
    }

    private record DocumentKey(String id, String contentType, String contentHash) {
        static DocumentKey of(Document document) {
            return new DocumentKey(document.id(), document.contentType(),
                    java.util.HexFormat.of().formatHex(sha256(document.content())));
        }
    }

    private record PolicyKey(org.acme.claims.policy.PolicyType type, LocalDate startDate, LocalDate endDate) {
    }

    private record CustomerInput(String customerId, List<PolicyKey> policies) {
    }

    private static byte[] sha256(byte[] content) {
        try {
            return java.security.MessageDigest.getInstance("SHA-256").digest(content);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private record RoutingDetails(ClaimStatus status, List<String> reasons) {
    }

    private static final class StepFailure extends Exception {
        private final String step;
        private final boolean transientFailure;

        StepFailure(String step, String reason) {
            this(step, reason, false);
        }

        StepFailure(String step, String reason, boolean transientFailure) {
            super(reason);
            this.step = step;
            this.transientFailure = transientFailure;
        }
    }

    private final DocumentService documents;
    private final PolicyService policies;
    private final PolicyFreshness freshness;
    private final EstimateExtractor extractor;
    private final DamageAssessor damageAssessor;
    private final CoverageChecker coverageChecker;
    private final FraudAgent fraudAgent;
    private final CustomerViewer customerViewer;
    private final ClaimRouter router;
    private final RoutingConfig routingConfig;
    private final DecisionRecorder decisions;
    private final AuditLog auditLog;
    private final ObjectMapper mapper;
    private final Clock clock;
    private final Semaphore slots;
    private final AssessmentRetryConfig retry;
    private final AgentUsageReport usage;
    private final TokenBudgetConfig budget;
    private final StepAnswers answers;
    private final PolicyConfig policyConfig;
    private final CurrentActor actor;

    public ClaimAssessor(DocumentService documents, PolicyService policies, PolicyFreshness freshness, EstimateExtractor extractor,
            DamageAssessor damageAssessor, CoverageChecker coverageChecker, FraudAgent fraudAgent,
            CustomerViewer customerViewer, ClaimRouter router, RoutingConfig routingConfig, DecisionRecorder decisions,
            AuditLog auditLog, ObjectMapper mapper, Clock clock, AssessmentLimitConfig limit,
            AssessmentRetryConfig retry, AgentUsageReport usage, TokenBudgetConfig budget, StepAnswers answers,
            PolicyConfig policyConfig, CurrentActor actor) {
        this.documents = documents;
        this.policies = policies;
        this.freshness = freshness;
        this.extractor = extractor;
        this.damageAssessor = damageAssessor;
        this.coverageChecker = coverageChecker;
        this.fraudAgent = fraudAgent;
        this.customerViewer = customerViewer;
        this.router = router;
        this.routingConfig = routingConfig;
        this.decisions = decisions;
        this.auditLog = auditLog;
        this.mapper = mapper;
        this.clock = clock;
        this.slots = new Semaphore(limit.maxParallelAssessments(), true);
        this.retry = retry;
        this.usage = usage;
        this.budget = budget;
        this.answers = answers;
        this.policyConfig = policyConfig;
        this.actor = actor;
    }

    /**
     * Assesses a claim: {@code REGISTERED} to {@code ASSESSING}, then, once the proposal is built and routed,
     * to {@code AWAITING_ADJUSTER}, {@code APPROVED} (when the router gives no reason) or {@code ASSESSMENT_FAILED}. Does nothing when the claim is unknown or already taken.
     *
     * Waits for a free slot first, at most {@code acme.claims.max-parallel-assessments} assessments run at the same
     * time, and the claim stays {@code REGISTERED} while it waits. The slot is given back when the assessment ends.
     *
     * @param claimId the id of the claim
     */
    public void assess(UUID claimId) {
        try {
            slots.acquire();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LOG.infof("Claim %s stopped waiting for a slot", claimId);
            return;
        }
        try {
            assessInSlot(claimId);
        } finally {
            slots.release();
        }
    }

    /**
     * Assesses a claim only when a slot is free right now. Never waits.
     *
     * @param claimId the id of the claim
     * @return {@code false} when every slot is taken and the claim was left untouched
     */
    public boolean tryAssess(UUID claimId) {
        if (!slots.tryAcquire()) {
            return false;
        }
        try {
            assessInSlot(claimId);
        } finally {
            slots.release();
        }
        return true;
    }

    private void assessInSlot(UUID claimId) {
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
        actor.runFor(claim.registeredBy(), () -> assessAndStore(claimId, claim));
    }

    /**
     * Runs for the person who filed the claim, so every audit entry of the assessment names them (ADR 0019).
     */
    private void assessAndStore(UUID claimId, Snapshot claim) {
        try {
            Proposed proposed = propose(claim);
            ProposalResponse proposal = proposed.response();
            String json = mapper.writeValueAsString(proposal);
            RoutingDecision routing = router.route(proposal);
            ClaimStatus status = routing.toAdjuster() ? ClaimStatus.AWAITING_ADJUSTER : ClaimStatus.APPROVED;
            QuarkusTransaction.requiringNew().run(() -> {
                finish(claimId, status, json, routing.reasons(), null, null, proposal.estimate().garageName(),
                        proposed.fraudLevel());
                StoredAnswer.deleteOf(claimId);
                ClaimEntity.<ClaimEntity>findById(claimId).reserveAmount = proposal.coverage().payableAmount();
                auditRouting(claimId, status, routing.reasons());
                if (!routing.toAdjuster()) {
                    approve(claimId, proposal, proposed.fraudLevel());
                }
            });
            LOG.infof("Claim %s proposed and routed to %s", claimId, status);
        } catch (StepFailure failure) {
            fail(claimId, failure);
        } catch (Exception e) {
            LOG.errorf("Claim %s assessment failed unexpectedly: %s", claimId, e.getClass().getName());
            fail(claimId, new StepFailure(AssessmentSteps.PROPOSAL, "The proposal could not be built"));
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

    /**
     * Ends the assessment of a claim. After a transient failure with attempts left, the claim goes back to
     * {@code REGISTERED} with the time of the next attempt; otherwise it ends in {@code ASSESSMENT_FAILED}.
     */
    private void fail(UUID claimId, StepFailure failure) {
        boolean retried = QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = ClaimEntity.findById(claimId);
            if (failure.transientFailure && claim.assessmentAttempts < retry.maxAssessmentAttempts()) {
                claim.status = ClaimStatus.REGISTERED;
                claim.nextAttemptAt = clock.instant()
                        .plus(AssessmentRetry.delayAfter(retry.assessmentRetryDelay(), claim.assessmentAttempts));
                return true;
            }
            finish(claimId, ClaimStatus.ASSESSMENT_FAILED, null, List.of(), failure.step, failure.getMessage(), null,
                    null);
            StoredAnswer.deleteOf(claimId);
            return false;
        });
        if (retried) {
            LOG.infof("Claim %s assessment failed at step %s for a transient reason, will be assessed again",
                    claimId, failure.step);
        } else {
            LOG.warnf("Claim %s assessment failed at step %s", claimId, failure.step);
        }
    }

    /**
     * Records the routing in the transaction that stores the status, so both are kept or both are lost.
     */
    private void auditRouting(UUID claimId, ClaimStatus status, List<String> reasons) {
        auditLog.record(claimId.toString(), "ClaimRouter", "routing",
                mapper.writeValueAsString(new RoutingDetails(status, reasons)));
    }

    /**
     * Approves the claim for its payable amount, by plain code. Runs in the transaction that stores the proposal.
     */
    private void approve(UUID claimId, ProposalResponse proposal, FraudLevel fraudLevel) {
        BigDecimal amount = proposal.coverage().payableAmount();
        String rationale = String.format(Locale.ROOT,
                "Approved automatically: fraud level %s, payable amount %,.2f EUR, not above the %,.2f EUR threshold.",
                fraudLevel, amount, routingConfig.amountThreshold());
        decisions.record(ClaimEntity.findById(claimId), ClaimOutcome.APPROVED, amount, AUTOMATIC, rationale);
    }

    private void auditCoverage(UUID claimId, CoverageResult coverage, Optional<Instant> commitTime) {
        auditLog.record(claimId.toString(), "CoverageChecker", "coverage", mapper.writeValueAsString(
                new CoverageDetails(coverage.covered(), coverage.payableAmount(), coverage.deductible(),
                        coverage.rationale(), commitTime.orElse(null))));
    }

    private Snapshot start(UUID claimId) {
        if (!ClaimEntity.startAssessment(claimId, clock.instant())) {
            return null;
        }
        ClaimEntity claim = ClaimEntity.findById(claimId);
        return new Snapshot(claim.id, claim.policyNumber, claim.incidentDate, claim.incidentType, claim.description,
                List.copyOf(claim.documentIds), claim.registeredBy);
    }

    private static void finish(UUID claimId, ClaimStatus status, String proposalJson,
            List<String> routingReasons, String step, String reason, String garageName, FraudLevel fraudLevel) {
        ClaimEntity claim = ClaimEntity.findById(claimId);
        claim.status = status;
        claim.proposalJson = proposalJson;
        claim.proposalTraceparent = proposalJson == null ? null : ProposalTrace.current();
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
            Document document = run(AssessmentSteps.DOCUMENTS, () -> documents.find(id))
                    .orElseThrow(() -> new StepFailure(AssessmentSteps.DOCUMENTS, "Unknown document: " + id));
            (document.contentType().startsWith("image/") ? photos : estimates).add(document);
        }
        if (estimates.isEmpty()) {
            throw new StepFailure(AssessmentSteps.ESTIMATE, "The claim has no estimate document");
        }
        if (photos.isEmpty()) {
            throw new StepFailure(AssessmentSteps.DAMAGE, "The claim has no photo");
        }
        checkBudget(claim.id(), AssessmentSteps.ESTIMATE);
        ExtractedEstimate estimate = run(AssessmentSteps.ESTIMATE, () -> answers.reuseOrRun(claim.id(),
                AssessmentSteps.ESTIMATE, estimates.getFirst().text(), ExtractedEstimate.class,
                () -> extractor.extract(claim.id(), estimates.getFirst().text())));
        checkBudget(claim.id(), AssessmentSteps.DAMAGE);
        DamageAssessment damage = run(AssessmentSteps.DAMAGE, () -> answers.reuseOrRun(claim.id(),
                AssessmentSteps.DAMAGE, DamageInput.of(claim.description(), photos), DamageAssessment.class,
                () -> damageAssessor.assess(claim.id(), claim.description(), photos)));
        Policy policy = policies.findPolicy(claim.policyNumber())
                .orElseThrow(() -> new StepFailure(AssessmentSteps.COVERAGE, "Unknown policy: " + claim.policyNumber(),
                        policyConfig.source() == PolicySource.VIEW));
        CoverageResult coverage = run(AssessmentSteps.COVERAGE, () -> coverageChecker.check(policy, claim.incidentDate(),
                claim.incidentType(), estimate.total()));
        run(AssessmentSteps.COVERAGE, () -> {
            auditCoverage(claim.id(), coverage, freshness.commitTimeOf(claim.policyNumber()));
            return coverage;
        });
        int previousClaims = run(AssessmentSteps.FRAUD, () -> QuarkusTransaction.requiringNew().call(() ->
                ClaimEntity.countEarlierOnPolicies(claim.id(), policies.policiesOf(policy.customerId()).stream()
                        .map(Policy::number).toList())));
        int suspiciousAtGarage = run(AssessmentSteps.FRAUD, () -> QuarkusTransaction.requiringNew().call(() ->
                ClaimEntity.countSuspiciousAtGarage(claim.id(), estimate.garageName())));
        FraudCase fraudCase = FraudCaseBuilder.build(claim.incidentType(), claim.incidentDate(), policy, damage,
                estimate, previousClaims, suspiciousAtGarage);
        checkBudget(claim.id(), AssessmentSteps.FRAUD);
        FraudAssessment fraud = run(AssessmentSteps.FRAUD, () -> answers.reuseOrRun(claim.id(),
                AssessmentSteps.FRAUD, fraudCase, FraudAssessment.class, () -> fraudAgent.assess(claim.id(), fraudCase)));
        checkBudget(claim.id(), AssessmentSteps.CUSTOMER);
        CustomerView customer = run(AssessmentSteps.CUSTOMER, () -> customer(claim.id(), policy.customerId()))
                .orElseThrow(() -> new StepFailure(AssessmentSteps.CUSTOMER, AssessmentSteps.reason(AssessmentSteps.CUSTOMER)));
        ProposalResponse response = new ProposalResponse(AssessmentSteps.toStep(estimate), AssessmentSteps.toStep(damage),
                new CoverageStep(coverage.covered(), coverage.payableAmount(), coverage.deductible(),
                        coverage.rationale()), AssessmentSteps.toStep(fraud), AssessmentSteps.toStep(customer));
        return new Proposed(response, fraud.level());
    }

    private Optional<CustomerView> customer(UUID claimId, String customerId) {
        List<PolicyKey> held = policies.policiesOf(customerId).stream()
                .map(p -> new PolicyKey(p.type(), p.startDate(), p.endDate())).toList();
        return Optional.ofNullable(answers.reuseOrRun(claimId, AssessmentSteps.CUSTOMER,
                new CustomerInput(customerId, held), CustomerView.class,
                () -> customerViewer.describe(claimId, customerId).orElse(null)));
    }

    /**
     * Stops the assessment before an agent step when the claim has spent its token budget. The failure is not
     * transient, so the claim is never assessed again.
     */
    private void checkBudget(UUID claimId, String step) throws StepFailure {
        long spent;
        try {
            spent = usage.tokensOf(claimId.toString());
        } catch (RuntimeException e) {
            LOG.warnf("Claim %s token usage could not be read before step %s: %s (root cause %s)", claimId, step,
                    e.getClass().getName(), rootCause(e).getClass().getName());
            throw new StepFailure(step, AssessmentSteps.TOKEN_USAGE_UNREADABLE_REASON,
                    ModelErrors.isTransient(e));
        }
        if (spent >= budget.tokenBudget()) {
            throw new StepFailure(step, AssessmentSteps.TOKEN_BUDGET_REASON);
        }
    }

    private static Throwable rootCause(Throwable error) {
        Throwable root = error;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root;
    }

    private interface Step<T> {
        T run();
    }

    /**
     * Runs one step. Any runtime failure of an agent or of the checker fails the assessment, so it is caught here.
     * The claim gets a fixed reason for the step, because the exception message can echo the prompt or the model
     * output. The class of the exception and of its root cause are logged, never a message.
     */
    private static <T> T run(String step, Step<T> action) throws StepFailure {
        try {
            return action.run();
        } catch (RuntimeException e) {
            LOG.warnf("Step %s failed: %s (root cause %s)", step, e.getClass().getName(),
                    rootCause(e).getClass().getName());
            throw new StepFailure(step, AssessmentSteps.reason(step), ModelErrors.isTransient(e));
        }
    }
}
