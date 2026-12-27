package org.acme.claims.estimate;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.acme.audit.AuditLog;
import org.acme.claims.AssessmentSteps;
import org.acme.claims.damage.HealthTermRedactor;
import org.acme.llm.LlmConfig;
import org.acme.tokenusage.TokenUsageDetails;
import org.acme.tokenusage.TokenUsageScope;
import org.acme.promptversion.PromptVersions;
import tools.jackson.databind.ObjectMapper;

/**
 * {@link EstimateExtractor} backed by the {@link EstimateAgent} AI Service. The agent bounds the call with its timeout.
 * The health terms of the estimate are redacted before the model and the audit entry see it.
 * It checks the answer and turns every failure into an {@link EstimateExtractionException}.
 */
@ApplicationScoped
public class LlmEstimateExtractor implements EstimateExtractor {

    private static final BigDecimal TOLERANCE = BigDecimal.ONE;

    private static final String ACTOR = "EstimateAgent";
    private static final String ACTION = "agent-call";

    private record Input(String text) {
    }

    private record Details(String model, String promptVersion, Input input, Object output, long durationMs,
            TokenUsageDetails tokenUsage) {
    }

    private final EstimateAgent agent;
    private final LlmConfig config;
    private final AuditLog auditLog;
    private final PromptVersions promptVersions;
    private final ObjectMapper mapper;
    private final HealthTermRedactor redactor;

    /**
     * Creates the extractor.
     *
     * @param agent the AI Service to call
     * @param config LLM configuration, for the model name
     * @param auditLog where the call is recorded
     * @param promptVersions computes the prompt version of the agent
     * @param mapper writes the details of the audit entry
     * @param redactor removes the health terms from the estimate before the model and the audit entry see it
     */
    @Inject
    public LlmEstimateExtractor(EstimateAgent agent, LlmConfig config,
            AuditLog auditLog, PromptVersions promptVersions, ObjectMapper mapper,
            HealthTermRedactor redactor) {
        this.agent = agent;
        this.config = config;
        this.auditLog = auditLog;
        this.promptVersions = promptVersions;
        this.mapper = mapper;
        this.redactor = redactor;
    }

    @Override
    public ExtractedEstimate extract(UUID claimId, String rawText) {
        if (rawText == null || rawText.isBlank()) {
            throw new EstimateExtractionException("The estimate text is null or blank");
        }
        String estimateText = redactor.redact(rawText);
        long start = System.nanoTime();
        try (TokenUsageScope tokens = TokenUsageScope.open()) {
            ExtractedEstimate estimate;
            try {
                estimate = map(callAgent(estimateText), estimateText);
            } catch (RuntimeException e) {
                audit(claimId, estimateText, AssessmentSteps.reason(AssessmentSteps.ESTIMATE), start,
                        tokens.usage());
                if (e instanceof EstimateExtractionException) {
                    throw e;
                }
                throw new EstimateExtractionException("The model answer cannot be mapped to an estimate", e);
            }
            audit(claimId, estimateText, AssessmentSteps.toStep(estimate), start, tokens.usage());
            return estimate;
        }
    }

    /**
     * Records the call. The exception of a failed write carries no message of the model or of the log.
     */
    private void audit(UUID claimId, String estimateText, Object output, long startNanos,
            TokenUsageDetails tokenUsage) {
        try {
            long durationMs = Duration.ofNanos(System.nanoTime() - startNanos).toMillis();
            String details = mapper.writeValueAsString(new Details(config.modelName(),
                    promptVersions.of(EstimateAgent.class), new Input(estimateText), output, durationMs, tokenUsage));
            auditLog.record(claimId.toString(), ACTOR, ACTION, details);
        } catch (RuntimeException e) {
            throw new EstimateExtractionException("The estimate call could not be recorded in the audit log");
        }
    }

    private EstimateAnswer callAgent(String estimateText) {
        try {
            return agent.extract(estimateText);
        } catch (RuntimeException e) {
            throw new EstimateExtractionException("The model call failed or its answer cannot be mapped", e);
        }
    }

    private static ExtractedEstimate map(EstimateAnswer answer, String estimateText) {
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
        return new ExtractedEstimate(garageName(text(answer.garageName(), "garageName"), estimateText),
                text(answer.vehiclePlate(), "vehiclePlate"), lineItems, answer.total(),
                text(answer.currency(), "currency"), consistent, Boolean.TRUE.equals(answer.textSteersModel()));
    }

    /**
     * The first line of the estimate that holds the answered name, ignoring case and outer spaces, without its outer
     * spaces. The model answer when no line holds it. The town on that line keeps two garages of one name apart.
     */
    private static String garageName(String answered, String estimateText) {
        String wanted = answered.strip().toLowerCase(Locale.ROOT);
        return estimateText.lines().map(String::strip)
                .filter(line -> line.toLowerCase(Locale.ROOT).contains(wanted))
                .findFirst().orElse(answered);
    }

    private static String text(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " is null or blank");
        }
        return value;
    }
}
