package org.acme.claims.estimate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.acme.redaction.RedactedText;
import org.acme.redaction.RedactionService;

/**
 * {@link EstimateExtractor} backed by the {@link EstimateAgent} AI Service. The agent bounds and records the call. The
 * health terms of the estimate are redacted before the model and the audit entry see it. The extractor maps the answer
 * and turns every failure into an {@link EstimateExtractionException}.
 */
@ApplicationScoped
public class LlmEstimateExtractor implements EstimateExtractor {

    private static final BigDecimal TOLERANCE = BigDecimal.ONE;

    private final EstimateAgent agent;
    private final RedactionService redactor;

    /**
     * Creates the extractor.
     *
     * @param agent the AI Service to call
     * @param redactor hides the health terms of the estimate before the model and the audit entry see it
     */
    @Inject
    public LlmEstimateExtractor(EstimateAgent agent, RedactionService redactor) {
        this.agent = agent;
        this.redactor = redactor;
    }

    @Override
    public ExtractedEstimate extract(UUID claimId, String rawText) {
        if (rawText == null || rawText.isBlank()) {
            throw new EstimateExtractionException("The estimate text is null or blank");
        }
        RedactedText redacted = redactor.redact(rawText);
        String estimateText = redacted.text();
        EstimateAnswer answer;
        try {
            answer = agent.extract(claimId, estimateText);
        } catch (RuntimeException e) {
            throw new EstimateExtractionException("The model call failed or its answer cannot be used", e);
        }
        try {
            return map(answer, estimateText, redacted);
        } catch (RuntimeException e) {
            throw new EstimateExtractionException("The model answer cannot be mapped to an estimate", e);
        }
    }

    private ExtractedEstimate map(EstimateAnswer answer, String estimateText, RedactedText redacted) {
        BigDecimal sum = answer.lineItems().stream().map(EstimateLineItem::amount).reduce(BigDecimal.ZERO,
                BigDecimal::add);
        boolean consistent = answer.total().subtract(sum).abs().compareTo(TOLERANCE) <= 0;
        return new ExtractedEstimate(redactor.unredact(garageName(answer.garageName(), estimateText), redacted), answer.vehiclePlate(),
                List.copyOf(answer.lineItems()), answer.total(), answer.currency(), consistent,
                Boolean.TRUE.equals(answer.textSteersModel()));
    }

    /**
     * The first line of the estimate that holds the answered name, ignoring case and outer spaces, without its outer
     * spaces. The model answer when no line holds it. The town on that line keeps two garages of one name apart.
     * The caller restores the redacted words of the name.
     */
    private static String garageName(String answered, String estimateText) {
        String wanted = answered.strip().toLowerCase(Locale.ROOT);
        return estimateText.lines().map(String::strip)
                .filter(line -> line.toLowerCase(Locale.ROOT).contains(wanted))
                .findFirst().orElse(answered);
    }
}
