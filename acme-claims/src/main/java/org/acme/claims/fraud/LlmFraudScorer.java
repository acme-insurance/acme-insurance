package org.acme.claims.fraud;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.model.chat.ChatModel;
import jakarta.enterprise.context.ApplicationScoped;
import org.acme.claims.llm.LlmConfig;

/**
 * {@link FraudScorer} backed by the chat model. It sends the derived facts of the {@link FraudCase} and nothing else.
 */
@ApplicationScoped
public class LlmFraudScorer implements FraudScorer {

    private static final ExecutorService EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();

    private static final String INSTRUCTIONS = """
            You score how suspicious an insurance claim looks, from derived facts only.
            Answer with a single JSON object and nothing else:
            {"level": "LOW" | "MEDIUM" | "HIGH", "signals": [string], "rationale": string}
            "signals" lists the facts that raised suspicion (empty if none); "rationale" explains the level.

            Facts:
            """;

    private final ChatModel chatModel;
    private final LlmConfig config;
    private final ObjectMapper mapper = new ObjectMapper();

    /**
     * Creates the agent.
     *
     * @param chatModel the model to call
     * @param config LLM configuration, including the timeout
     */
    public LlmFraudScorer(ChatModel chatModel, LlmConfig config) {
        this.chatModel = chatModel;
        this.config = config;
    }

    @Override
    public FraudAssessment score(FraudCase fraudCase) {
        String answer = callModel(INSTRUCTIONS + describe(fraudCase));
        try {
            return map(mapper.readTree(stripFences(answer)));
        } catch (IOException | RuntimeException e) {
            throw new FraudScoringException("The model answer cannot be mapped to an assessment", e);
        }
    }

    private static String describe(FraudCase c) {
        return """
                - incidentType: %s
                - incidentDate: %s
                - claimedAmount: %s
                - daysSinceLastCoverChange: %d
                - damageConsistentWithDescription: %s
                - estimateConsistent: %s
                - previousClaimsCount: %d
                """.formatted(c.incidentType(), c.incidentDate(), c.claimedAmount().toPlainString(),
                c.daysSinceLastCoverChange(), c.damageConsistentWithDescription(), c.estimateConsistent(),
                c.previousClaimsCount());
    }

    private String callModel(String prompt) {
        Future<String> future = EXECUTOR.submit(() -> chatModel.chat(prompt));
        try {
            return future.get(config.timeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new FraudScoringException("The model did not answer within " + config.timeout(), e);
        } catch (ExecutionException e) {
            throw new FraudScoringException("The model call failed", e.getCause());
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new FraudScoringException("Interrupted while waiting for the model", e);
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

    private static FraudAssessment map(JsonNode json) {
        FraudLevel level = FraudLevel.valueOf(json.required("level").asText());
        JsonNode signalNodes = json.required("signals");
        if (!signalNodes.isArray()) {
            throw new IllegalArgumentException("signals is not an array");
        }
        List<String> signals = new ArrayList<>();
        signalNodes.forEach(s -> signals.add(s.asText()));
        String rationale = json.required("rationale").asText();
        if (rationale.isBlank()) {
            throw new IllegalArgumentException("rationale is empty");
        }
        return new FraudAssessment(level, signals, rationale);
    }
}
