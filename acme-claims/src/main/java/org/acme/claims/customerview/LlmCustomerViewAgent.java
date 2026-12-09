package org.acme.claims.customerview;

import java.io.IOException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.util.List;
import java.util.Optional;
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
import org.acme.claims.policy.Customer;
import org.acme.claims.policy.Policy;
import org.acme.claims.policy.PolicyService;
import org.acme.claims.policy.PolicyType;

/**
 * {@link CustomerViewAgent} backed by the chat model. Code derives the products and the tenure; the model answers the
 * value tier, the retention risk and the summary. The prompt holds only the product type and status of each policy,
 * the tenure and the number of policies: no medical data, no names, no identifiers.
 */
@ApplicationScoped
public class LlmCustomerViewAgent implements CustomerViewAgent {

    private static final ExecutorService EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();

    private static final String INSTRUCTIONS = """
            You assess what a customer is worth to an insurer, so that a claims adjuster sees what a denial might cost.
            Answer with a single JSON object and nothing else:
            {"valueTier": "LOW"|"MEDIUM"|"HIGH", "retentionRisk": "LOW"|"MEDIUM"|"HIGH", "summary": string}

            Customer facts:
            """;

    private final PolicyService policyService;
    private final ChatModel chatModel;
    private final LlmConfig config;
    private final Clock clock;
    private final ObjectMapper mapper = new ObjectMapper();

    /**
     * Creates the agent.
     *
     * @param policyService source of the customer and policy data
     * @param chatModel     the model to call
     * @param config        LLM configuration, including the timeout
     * @param clock         the clock used to compute the tenure
     */
    public LlmCustomerViewAgent(PolicyService policyService, ChatModel chatModel, LlmConfig config, Clock clock) {
        this.policyService = policyService;
        this.chatModel = chatModel;
        this.config = config;
        this.clock = clock;
    }

    @Override
    public Optional<CustomerView> describe(String customerId) {
        Optional<Customer> found = policyService.findCustomer(customerId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        LocalDate today = LocalDate.now(clock);
        List<Policy> policies = policyService.policiesOf(customerId);
        int tenureYears = Math.max(0, Period.between(found.get().customerSince(), today).getYears());
        List<PolicyType> products = policies.stream().map(Policy::type).distinct().toList();

        String answer = callModel(INSTRUCTIONS + facts(policies, tenureYears, today));
        try {
            JsonNode json = mapper.readTree(stripFences(answer));
            return Optional.of(new CustomerView(customerId, products, tenureYears,
                    ValueTier.valueOf(json.required("valueTier").asText()),
                    RetentionRisk.valueOf(json.required("retentionRisk").asText()),
                    text(json.required("summary"))));
        } catch (IOException | RuntimeException e) {
            throw new CustomerViewException("The model answer cannot be mapped to a customer view", e);
        }
    }

    private static String facts(List<Policy> policies, int tenureYears, LocalDate today) {
        StringBuilder facts = new StringBuilder();
        facts.append("Tenure: ").append(tenureYears).append(" years\n");
        facts.append("Number of policies: ").append(policies.size()).append('\n');
        for (Policy policy : policies) {
            facts.append("- ").append(policy.type()).append(", ").append(status(policy, today)).append('\n');
        }
        return facts.toString();
    }

    private static String status(Policy policy, LocalDate today) {
        if (today.isBefore(policy.startDate())) {
            return "NOT_STARTED";
        }
        return today.isAfter(policy.endDate()) ? "EXPIRED" : "ACTIVE";
    }

    private static String text(JsonNode node) {
        if (!node.isTextual() || node.asText().isBlank()) {
            throw new IllegalArgumentException("summary is not a text");
        }
        return node.asText();
    }

    private String callModel(String prompt) {
        Future<String> future = EXECUTOR.submit(() -> chatModel.chat(prompt));
        try {
            return future.get(config.timeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new CustomerViewException("The model did not answer within " + config.timeout(), e);
        } catch (ExecutionException e) {
            throw new CustomerViewException("The model call failed", e.getCause());
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new CustomerViewException("Interrupted while waiting for the model", e);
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
}
