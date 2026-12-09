package org.acme.claims.fraud;

import java.util.concurrent.ExecutorService;

import io.quarkus.virtual.threads.VirtualThreads;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.acme.claims.llm.LlmCalls;
import org.acme.claims.llm.LlmConfig;

/**
 * {@link FraudScorer} backed by the {@link FraudAgent} AI Service. It bounds the call with the LLM timeout and turns
 * every failure, including an unusable answer, into a {@link FraudScoringException}.
 */
@ApplicationScoped
public class LlmFraudScorer implements FraudScorer {

    private final FraudAgent agent;
    private final LlmCalls calls;

    /**
     * Creates the scorer.
     *
     * @param agent the AI Service to call
     * @param config LLM configuration, including the timeout
     * @param executor the Quarkus virtual-thread executor running the agent calls
     */
    @Inject
    public LlmFraudScorer(FraudAgent agent, LlmConfig config, @VirtualThreads ExecutorService executor) {
        this.agent = agent;
        this.calls = new LlmCalls(config, executor);
    }

    @Override
    public FraudAssessment score(FraudCase fraudCase) {
        FraudAssessment assessment = calls.call(() -> agent.assess(fraudCase), FraudScoringException::new);
        if (assessment == null || assessment.level() == null || assessment.rationale() == null
                || assessment.rationale().isBlank()) {
            throw new FraudScoringException("The model answer has no level or no rationale");
        }
        return assessment;
    }
}
