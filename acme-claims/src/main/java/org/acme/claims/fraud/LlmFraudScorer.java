package org.acme.claims.fraud;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import jakarta.enterprise.context.ApplicationScoped;
import org.acme.claims.llm.LlmConfig;

/**
 * {@link FraudScorer} backed by the {@link FraudAgent} AI Service. It bounds the call with the LLM timeout and turns
 * every failure, including an unusable answer, into a {@link FraudScoringException}.
 */
@ApplicationScoped
public class LlmFraudScorer implements FraudScorer {

    private static final ExecutorService EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();

    private final FraudAgent agent;
    private final LlmConfig config;

    /**
     * Creates the scorer.
     *
     * @param agent the AI Service to call
     * @param config LLM configuration, including the timeout
     */
    public LlmFraudScorer(FraudAgent agent, LlmConfig config) {
        this.agent = agent;
        this.config = config;
    }

    @Override
    public FraudAssessment score(FraudCase fraudCase) {
        Future<FraudAssessment> future = EXECUTOR.submit(() -> agent.assess(fraudCase));
        FraudAssessment assessment;
        try {
            assessment = future.get(config.timeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new FraudScoringException("The model did not answer within " + config.timeout(), e);
        } catch (ExecutionException e) {
            throw new FraudScoringException("The model call failed or its answer cannot be mapped", e.getCause());
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new FraudScoringException("Interrupted while waiting for the model", e);
        }
        if (assessment == null || assessment.level() == null || assessment.rationale() == null
                || assessment.rationale().isBlank()) {
            throw new FraudScoringException("The model answer has no level or no rationale");
        }
        return assessment;
    }
}
