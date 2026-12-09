package org.acme.claims.estimate;

import java.util.concurrent.ExecutorService;

import io.quarkus.virtual.threads.VirtualThreads;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.acme.claims.llm.LlmConfig;

/**
 * {@link EstimateExtractor} backed by the {@link EstimateAgent} AI Service.
 */
@ApplicationScoped
public class LlmEstimateExtractor implements EstimateExtractor {

    /**
     * Creates the extractor.
     *
     * @param agent the AI Service to call
     * @param config LLM configuration, including the timeout
     * @param executor the Quarkus virtual-thread executor running the agent calls
     */
    @Inject
    public LlmEstimateExtractor(EstimateAgent agent, LlmConfig config, @VirtualThreads ExecutorService executor) {
    }

    @Override
    public ExtractedEstimate extract(String estimateText) {
        throw new UnsupportedOperationException();
    }
}
