package org.acme.claims.estimate;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.fasterxml.jackson.databind.JsonNode;
import dev.langchain4j.model.chat.ChatModel;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.acme.claims.llm.LlmConfig;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * {@link EstimateExtractor} backed by the chat model.
 */
@ApplicationScoped
public class LlmEstimateExtractor implements EstimateExtractor {

    private final ChatModel chatModel;
    private final LlmConfig config;
    private final ExecutorService executor;
    private static final BigDecimal TOLERANCE = BigDecimal.ONE;

    private static final String INSTRUCTIONS = """
            Extract the data of this garage estimate. Answer with a single JSON object and nothing else:
            {"garageName": string, "vehiclePlate": string, "currency": ISO code,
             "total": number, "lineItems": [{"description": string, "amount": number}]}

            Estimate:
            """;

    private final ObjectMapper mapper = new ObjectMapper();

    /**
     * Creates the agent.
     *
     * @param chatModel the model to call
     * @param config LLM configuration, including the timeout
     */
    @Inject
    public LlmEstimateExtractor(ChatModel chatModel, LlmConfig config) {
        this(chatModel, config, Executors.newVirtualThreadPerTaskExecutor());
    }

    /**
     * Creates the agent with an explicit executor, which this bean owns and closes.
     *
     * @param chatModel the model to call
     * @param config LLM configuration, including the timeout
     * @param executor the executor running the model calls
     */
    LlmEstimateExtractor(ChatModel chatModel, LlmConfig config, ExecutorService executor) {
        this.chatModel = chatModel;
        this.config = config;
        this.executor = executor;
    }

    /**
     * Closes the executor when the bean is destroyed.
     */
    @PreDestroy
    void close() {
        executor.close();
    }

    @Override
    public ExtractedEstimate extract(String estimateText) {
        if (estimateText == null || estimateText.isBlank()) {
            throw new EstimateExtractionException("The estimate text is null or blank");
        }
        String answer = callModel(INSTRUCTIONS + estimateText);
        try {
            return map(mapper.readTree(stripFences(answer)));
        } catch (IOException | RuntimeException e) {
            throw new EstimateExtractionException("The model answer cannot be mapped to an estimate", e);
        }
    }

    private String callModel(String prompt) {
        Future<String> future = executor.submit(() -> chatModel.chat(prompt));
        try {
            return future.get(config.timeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new EstimateExtractionException("The model did not answer within " + config.timeout(), e);
        } catch (ExecutionException e) {
            throw new EstimateExtractionException("The model call failed", e.getCause());
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new EstimateExtractionException("Interrupted while waiting for the model", e);
        }
    }

    private static String stripFences(String answer) {
        String text = answer == null ? "" : answer.strip();
        if (text.startsWith("```")) {
            int start = text.indexOf('\n');
            int end = text.lastIndexOf("```");
            if (start >= 0 && end > start) {
                text = text.substring(start + 1, end).strip();
            }
        }
        return text;
    }

    private static ExtractedEstimate map(JsonNode json) {
        JsonNode items = json.required("lineItems");
        if (!items.isArray()) {
            throw new IllegalArgumentException("lineItems is not an array");
        }
        List<EstimateLineItem> lineItems = new ArrayList<>();
        BigDecimal sum = BigDecimal.ZERO;
        for (JsonNode item : items) {
            BigDecimal amount = amount(item.required("amount"));
            lineItems.add(new EstimateLineItem(item.required("description").asText(), amount));
            sum = sum.add(amount);
        }
        BigDecimal total = amount(json.required("total"));
        boolean consistent = total.subtract(sum).abs().compareTo(TOLERANCE) <= 0;
        return new ExtractedEstimate(text(json, "garageName"), text(json, "vehiclePlate"),
                lineItems, total, text(json, "currency"), consistent);
    }

    private static String text(JsonNode json, String field) {
        JsonNode node = json.required(field);
        if (!node.isTextual() || node.asText().isBlank()) {
            throw new IllegalArgumentException(field + " is null, blank or not a string");
        }
        return node.asText();
    }

    private static BigDecimal amount(JsonNode node) {
        if (!node.isNumber()) {
            throw new IllegalArgumentException("Not a number: " + node.getNodeType());
        }
        return node.decimalValue();
    }
}
