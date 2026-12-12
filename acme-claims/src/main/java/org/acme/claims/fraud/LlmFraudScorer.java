package org.acme.claims.fraud;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ExecutorService;

import io.quarkus.virtual.threads.VirtualThreads;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.acme.audit.AuditLog;
import org.acme.claims.AssessmentSteps;
import org.acme.claims.llm.LlmCalls;
import org.acme.claims.llm.LlmConfig;
import org.acme.promptversion.PromptVersions;
import tools.jackson.databind.ObjectMapper;

/**
 * {@link FraudScorer} backed by the {@link FraudAgent} AI Service. It bounds the call with the LLM timeout and turns
 * every failure, including an answer the guardrail still rejects after its reprompt, into a {@link FraudScoringException}.
 */
@ApplicationScoped
public class LlmFraudScorer implements FraudScorer {

    private static final String ACTOR = "FraudAgent";
    private static final String ACTION = "agent-call";

    private record Details(String model, String promptVersion, FraudCase input, Object output, long durationMs) {
    }

    private final FraudAgent agent;
    private final LlmCalls calls;
    private final LlmConfig config;
    private final AuditLog auditLog;
    private final PromptVersions promptVersions;
    private final ObjectMapper mapper;

    /**
     * Creates the scorer.
     *
     * @param agent the AI Service to call
     * @param config LLM configuration, including the timeout
     * @param executor the Quarkus virtual-thread executor running the agent calls
     * @param auditLog where the call is recorded
     * @param promptVersions computes the prompt version of the agent
     * @param mapper writes the details of the audit entry
     */
    @Inject
    public LlmFraudScorer(FraudAgent agent, LlmConfig config, @VirtualThreads ExecutorService executor,
            AuditLog auditLog, PromptVersions promptVersions, ObjectMapper mapper) {
        this.agent = agent;
        this.calls = new LlmCalls(config, executor);
        this.config = config;
        this.auditLog = auditLog;
        this.promptVersions = promptVersions;
        this.mapper = mapper;
    }

    @Override
    public FraudAssessment score(UUID claimId, FraudCase fraudCase) {
        long start = System.nanoTime();
        FraudAssessment assessment;
        try {
            assessment = calls.call(() -> agent.assess(fraudCase), FraudScoringException::new);
        } catch (RuntimeException e) {
            audit(claimId, fraudCase, AssessmentSteps.reason(AssessmentSteps.FRAUD), start);
            throw e;
        }
        audit(claimId, fraudCase, AssessmentSteps.toStep(assessment), start);
        return assessment;
    }

    /**
     * Records the call. The exception of a failed write carries no message of the model or of the log.
     */
    private void audit(UUID claimId, FraudCase fraudCase, Object output, long startNanos) {
        try {
            long durationMs = Duration.ofNanos(System.nanoTime() - startNanos).toMillis();
            String details = mapper.writeValueAsString(new Details(config.modelName(),
                    promptVersions.of(FraudAgent.class), fraudCase, output, durationMs));
            auditLog.record(claimId.toString(), ACTOR, ACTION, details);
        } catch (RuntimeException e) {
            throw new FraudScoringException("The fraud call could not be recorded in the audit log");
        }
    }
}
