package org.acme.claims.estimate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.acme.claims.damage.HealthTermRedactor;

/**
 * {@link EstimateExtractor} backed by the {@link EstimateAgent} AI Service. The agent bounds and records the call. The
 * health terms of the estimate are redacted before the model and the audit entry see it. The extractor maps the answer
 * and turns every failure into an {@link EstimateExtractionException}.
 */
@ApplicationScoped
public class LlmEstimateExtractor implements EstimateExtractor {

    private static final BigDecimal TOLERANCE = BigDecimal.ONE;

    private final EstimateAgent agent;
    private final HealthTermRedactor redactor;

    /**
     * Creates the extractor.
     *
     * @param agent the AI Service to call
     * @param redactor removes the health terms from the estimate before the model and the audit entry see it
     */
    @Inject
    public LlmEstimateExtractor(EstimateAgent agent, HealthTermRedactor redactor) {
        this.agent = agent;
        this.redactor = redactor;
    }

    @Override
    public ExtractedEstimate extract(UUID claimId, String rawText) {
        if (rawText == null || rawText.isBlank()) {
            throw new EstimateExtractionException("The estimate text is null or blank");
        }
        String estimateText = redactor.redact(rawText);
        EstimateAnswer answer;
        try {
            answer = agent.extract(claimId, estimateText);
        } catch (RuntimeException e) {
            throw new EstimateExtractionException("The model call failed or its answer cannot be used", e);
        }
        try {
            return map(answer, estimateText);
        } catch (RuntimeException e) {
            throw new EstimateExtractionException("The model answer cannot be mapped to an estimate", e);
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
