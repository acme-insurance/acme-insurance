package org.acme.crm.offer;

import java.time.Duration;

import jakarta.enterprise.context.ApplicationScoped;
import org.acme.audit.AuditLog;
import org.acme.crm.llm.LlmConfig;
import org.acme.promptversion.PromptVersions;
import tools.jackson.databind.ObjectMapper;

/**
 * {@link HailOfferWriter} backed by the {@link OfferAgent} AI Service. The agent bounds the call with its timeout. The
 * writer turns every failure into a {@link HailOfferException} and records every call, failed or not, in the audit log.
 */
@ApplicationScoped
public class LlmHailOfferWriter implements HailOfferWriter {

    private static final String ACTOR = "OfferAgent";
    private static final String ACTION = "agent-call";

    private record Failure(String failed) {
    }

    private record Details(String model, String promptVersion, OfferFacts input, Object output, long durationMs) {
    }

    private final OfferAgent agent;
    private final LlmConfig config;
    private final AuditLog auditLog;
    private final PromptVersions promptVersions;
    private final ObjectMapper mapper;

    /**
     * Creates the writer.
     *
     * @param agent the AI Service to call
     * @param config LLM configuration, for the model name
     * @param auditLog where the call is recorded
     * @param promptVersions computes the prompt version of the agent
     * @param mapper writes the details of the audit entry
     */
    public LlmHailOfferWriter(OfferAgent agent, LlmConfig config, AuditLog auditLog, PromptVersions promptVersions,
            ObjectMapper mapper) {
        this.agent = agent;
        this.config = config;
        this.auditLog = auditLog;
        this.promptVersions = promptVersions;
        this.mapper = mapper;
    }

    @Override
    public HailOffer write(OfferFacts facts, String auditSubject) {
        long start = System.nanoTime();
        HailOffer offer;
        try {
            offer = agent.write(facts);
        } catch (RuntimeException e) {
            audit(auditSubject, facts, new Failure("The model call failed or timed out"), start);
            throw new HailOfferException("The model call failed", e);
        }
        audit(auditSubject, facts, offer, start);
        return offer;
    }

    /**
     * Records the call. The exception of a failed write carries no message of the model or of the log.
     */
    private void audit(String subject, OfferFacts facts, Object output, long startNanos) {
        try {
            long durationMs = Duration.ofNanos(System.nanoTime() - startNanos).toMillis();
            String details = mapper.writeValueAsString(new Details(config.modelName(),
                    promptVersions.of(OfferAgent.class), facts, output, durationMs));
            auditLog.record(subject, ACTOR, ACTION, details);
        } catch (RuntimeException e) {
            throw new HailOfferException("The offer call could not be recorded in the audit log");
        }
    }
}
