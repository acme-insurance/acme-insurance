package org.acme.claims.assessment;

import jakarta.inject.Singleton;
import jakarta.enterprise.inject.Alternative;
import org.acme.agentusage.AgentUsageReport;
import org.acme.audit.AuditLog;
import org.acme.claims.AssessmentLimitConfig;
import org.acme.claims.AssessmentRetryConfig;
import org.acme.claims.TokenBudgetConfig;
import org.acme.claims.ClaimAssessor;
import org.acme.claims.DecisionRecorder;
import org.acme.claims.coverage.CoverageChecker;
import org.acme.claims.customerview.CustomerViewer;
import org.acme.claims.damage.DamageAssessor;
import org.acme.claims.documents.DocumentService;
import org.acme.claims.estimate.EstimateExtractor;
import org.acme.claims.fraud.FraudAgent;
import org.acme.claims.policy.PolicyFreshness;
import org.acme.claims.policy.PolicyService;
import org.acme.claims.routing.ClaimRouter;
import org.acme.claims.routing.RoutingConfig;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.util.UUID;

/**
 * Test double for the assessor: the real assessor, except that the start of one chosen claim throws. Every other
 * claim goes through the real code path, so the test does not depend on how often the job reads the clock. It is a
 * singleton because the real assessor has no no-args constructor, so it cannot be a client proxy.
 */
@Alternative
@Singleton
public class FailingStartAssessor extends ClaimAssessor {

    /**
     * What the failing start throws. The message holds a fake personal value, to check that logs never copy it.
     */
    public static class StartFailure extends IllegalStateException {
        public StartFailure() {
            super("Marie Dupont, 12 rue des Lilas");
        }
    }

    private volatile UUID failingClaim;

    public FailingStartAssessor(DocumentService documents, PolicyService policies, PolicyFreshness freshness, EstimateExtractor extractor,
            DamageAssessor damageAssessor, CoverageChecker coverageChecker, FraudAgent fraudAgent,
            CustomerViewer customerViewer, ClaimRouter router, RoutingConfig routingConfig, DecisionRecorder decisions,
            AuditLog auditLog, ObjectMapper mapper, Clock clock, AssessmentLimitConfig limit,
            AssessmentRetryConfig retry, AgentUsageReport usage, TokenBudgetConfig budget,
            org.acme.claims.StepAnswers answers, org.acme.claims.policy.PolicyConfig policyConfig,
            org.acme.identity.CurrentActor actor) {
        super(documents, policies, freshness, extractor, damageAssessor, coverageChecker, fraudAgent, customerViewer, router,
                routingConfig, decisions, auditLog, mapper, clock, limit, retry, usage, budget, answers, policyConfig, actor);
    }

    /**
     * Makes the start of this claim throw.
     *
     * @param claimId the id of the claim whose start fails
     */
    public void failStartOf(UUID claimId) {
        failingClaim = claimId;
    }

    /**
     * Makes every start go through the real code path again.
     */
    public void reset() {
        failingClaim = null;
    }

    @Override
    public boolean tryAssess(UUID claimId) {
        if (claimId.equals(failingClaim)) {
            throw new StartFailure();
        }
        return super.tryAssess(claimId);
    }
}
