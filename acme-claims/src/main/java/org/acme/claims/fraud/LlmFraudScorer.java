package org.acme.claims.fraud;

import java.time.Duration;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.acme.audit.AuditLog;
import org.acme.claims.AssessmentSteps;
import org.acme.llm.LlmConfig;
import org.acme.tokenusage.TokenUsageDetails;
import org.acme.tokenusage.TokenUsageScope;
import org.acme.promptversion.PromptVersions;
import tools.jackson.databind.ObjectMapper;

/**
 * {@link FraudScorer} backed by the {@link FraudAgent} AI Service. The agent bounds the call with its timeout. The scorer turns
 * every failure, including an answer the guardrail still rejects after its reprompt, into a {@link FraudScoringException}.
 */
@ApplicationScoped
public class LlmFraudScorer implements FraudScorer {

    private static final String ACTOR = "FraudAgent";
    private static final String ACTION = "agent-call";

    private record Details(String model, String promptVersion, FraudCase input, Object output, long durationMs,
            TokenUsageDetails tokenUsage) {
    }

    private final FraudAgent agent;
    private final LlmConfig config;
    private final AuditLog auditLog;
    private final PromptVersions promptVersions;
    private final ObjectMapper mapper;

    /**
     * Creates the scorer.
     *
     * @param agent the AI Service to call
     * @param config LLM configuration, for the model name
     * @param auditLog where the call is recorded
     * @param promptVersions computes the prompt version of the agent
     * @param mapper writes the details of the audit entry
     */
    @Inject
    public LlmFraudScorer(FraudAgent agent, LlmConfig config,
            AuditLog auditLog, PromptVersions promptVersions, ObjectMapper mapper) {
        this.agent = agent;
        this.config = config;
        this.auditLog = auditLog;
        this.promptVersions = promptVersions;
        this.mapper = mapper;
    }

    @Override
    public FraudAssessment score(UUID claimId, FraudCase fraudCase) {
        long start = System.nanoTime();
        try (TokenUsageScope tokens = TokenUsageScope.open()) {
            FraudAssessment assessment;
            try {
                assessment = call(claimId, fraudCase);
            } catch (RuntimeException e) {
                audit(claimId, fraudCase, AssessmentSteps.reason(AssessmentSteps.FRAUD), start, tokens.usage());
                throw e;
            }
            audit(claimId, fraudCase, AssessmentSteps.toStep(assessment), start, tokens.usage());
            return assessment;
        }
    }

    private FraudAssessment call(UUID claimId, FraudCase fraudCase) {
        try {
            return agent.assess(claimId, fraudCase);
        } catch (RuntimeException e) {
            throw new FraudScoringException("The model call failed or its answer cannot be mapped", e);
        }
    }

    /**
     * Records the call. The exception of a failed write carries no message of the model or of the log.
     */
    private void audit(UUID claimId, FraudCase fraudCase, Object output, long startNanos,
            TokenUsageDetails tokenUsage) {
        try {
            long durationMs = Duration.ofNanos(System.nanoTime() - startNanos).toMillis();
            String details = mapper.writeValueAsString(new Details(config.modelName(),
                    promptVersions.of(FraudAgent.class), fraudCase, output, durationMs, tokenUsage));
            auditLog.record(claimId.toString(), ACTOR, ACTION, details);
        } catch (RuntimeException e) {
            throw new FraudScoringException("The fraud call could not be recorded in the audit log");
        }
    }
}
