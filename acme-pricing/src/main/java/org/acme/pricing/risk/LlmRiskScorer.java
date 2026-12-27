package org.acme.pricing.risk;

import java.time.Duration;

import org.acme.audit.AuditLog;
import org.acme.llm.LlmConfig;
import org.acme.promptversion.PromptVersions;
import org.acme.tokenusage.TokenUsageDetails;
import org.acme.tokenusage.TokenUsageScope;

import jakarta.enterprise.context.ApplicationScoped;
import tools.jackson.databind.ObjectMapper;

/**
 * {@link RiskScorer} backed by the {@link RiskAgent} AI Service. The agent bounds the call with its timeout. The
 * scorer turns every failure into a {@link RiskException} and records every call, failed or not, in the audit log.
 */
@ApplicationScoped
public class LlmRiskScorer implements RiskScorer {

    private static final String ACTOR = "RiskAgent";
    private static final String ACTION = "agent-call";

    private record Failure(String failed) {
    }

    private record Details(String model, String promptVersion, RiskFacts input, Object output, long durationMs,
            TokenUsageDetails tokenUsage) {
    }

    private final RiskAgent agent;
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
    public LlmRiskScorer(RiskAgent agent, LlmConfig config, AuditLog auditLog, PromptVersions promptVersions,
            ObjectMapper mapper) {
        this.agent = agent;
        this.config = config;
        this.auditLog = auditLog;
        this.promptVersions = promptVersions;
        this.mapper = mapper;
    }

    @Override
    public RiskAssessment score(String auditSubject, RiskFacts facts) {
        long start = System.nanoTime();
        try (TokenUsageScope tokens = TokenUsageScope.open()) {
            RiskAssessment assessment;
            try {
                assessment = agent.assess(auditSubject, facts);
            } catch (RuntimeException e) {
                audit(auditSubject, facts, new Failure("The model call failed or timed out"), start, tokens.usage());
                throw new RiskException("The model call failed", e);
            }
            if (assessment == null || assessment.level() == null || assessment.rationale() == null
                    || assessment.rationale().isBlank()) {
                audit(auditSubject, facts, new Failure("The model answer has no level or no rationale"), start,
                        tokens.usage());
                throw new RiskException("The model answer is unusable");
            }
            audit(auditSubject, facts, assessment, start, tokens.usage());
            return assessment;
        }
    }

    /**
     * Records the call. The exception of a failed write carries no message of the model or of the log.
     */
    private void audit(String subject, RiskFacts facts, Object output, long startNanos,
            TokenUsageDetails tokenUsage) {
        try {
            long durationMs = Duration.ofNanos(System.nanoTime() - startNanos).toMillis();
            String details = mapper.writeValueAsString(new Details(config.modelName(),
                    promptVersions.of(RiskAgent.class), facts, output, durationMs, tokenUsage));
            auditLog.record(subject, ACTOR, ACTION, details);
        } catch (RuntimeException e) {
            throw new RiskException("The risk call could not be recorded in the audit log");
        }
    }
}
