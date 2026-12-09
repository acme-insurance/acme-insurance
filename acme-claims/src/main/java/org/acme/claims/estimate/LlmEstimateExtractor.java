package org.acme.claims.estimate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import io.quarkus.virtual.threads.VirtualThreads;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.acme.claims.llm.LlmConfig;

/**
 * {@link EstimateExtractor} backed by the {@link EstimateAgent} AI Service. It bounds the call with the LLM timeout,
 * checks the answer and turns every failure into an {@link EstimateExtractionException}.
 */
@ApplicationScoped
public class LlmEstimateExtractor implements EstimateExtractor {

    private static final BigDecimal TOLERANCE = BigDecimal.ONE;

    private final EstimateAgent agent;
    private final LlmConfig config;
    private final ExecutorService executor;

    /**
     * Creates the extractor.
     *
     * @param agent the AI Service to call
     * @param config LLM configuration, including the timeout
     * @param executor the Quarkus virtual-thread executor running the agent calls
     */
    @Inject
    public LlmEstimateExtractor(EstimateAgent agent, LlmConfig config, @VirtualThreads ExecutorService executor) {
        this.agent = agent;
        this.config = config;
        this.executor = executor;
    }

    @Override
    public ExtractedEstimate extract(String estimateText) {
        if (estimateText == null || estimateText.isBlank()) {
            throw new EstimateExtractionException("The estimate text is null or blank");
        }
        EstimateAnswer answer = callAgent(estimateText);
        try {
            return map(answer);
        } catch (RuntimeException e) {
            throw new EstimateExtractionException("The model answer cannot be mapped to an estimate", e);
        }
    }

    private EstimateAnswer callAgent(String estimateText) {
        Future<EstimateAnswer> future = executor.submit(() -> agent.extract(estimateText));
        try {
            return future.get(config.timeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new EstimateExtractionException("The model did not answer within " + config.timeout(), e);
        } catch (ExecutionException e) {
            throw new EstimateExtractionException("The model call failed or its answer cannot be mapped",
                    e.getCause());
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new EstimateExtractionException("Interrupted while waiting for the model", e);
        }
    }

    private static ExtractedEstimate map(EstimateAnswer answer) {
        if (answer == null || answer.lineItems() == null) {
            throw new IllegalArgumentException("The answer or its line items are missing");
        }
        List<EstimateLineItem> lineItems = new ArrayList<>();
        BigDecimal sum = BigDecimal.ZERO;
        for (EstimateLineItem item : answer.lineItems()) {
            if (item == null || item.amount() == null) {
                throw new IllegalArgumentException("A line item or its amount is missing");
            }
            text(item.description(), "description");
            lineItems.add(item);
            sum = sum.add(item.amount());
        }
        if (answer.total() == null) {
            throw new IllegalArgumentException("total is missing");
        }
        boolean consistent = answer.total().subtract(sum).abs().compareTo(TOLERANCE) <= 0;
        return new ExtractedEstimate(text(answer.garageName(), "garageName"),
                text(answer.vehiclePlate(), "vehiclePlate"), lineItems, answer.total(),
                text(answer.currency(), "currency"), consistent);
    }

    private static String text(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " is null or blank");
        }
        return value;
    }
}
