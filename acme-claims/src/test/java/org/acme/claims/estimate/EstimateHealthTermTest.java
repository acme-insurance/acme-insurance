package org.acme.claims.estimate;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.acme.audit.RecordingAuditLog;
import org.acme.claims.damage.HealthRedactionConfig;
import org.acme.claims.damage.HealthTermRedactor;
import org.acme.llm.TestLlmConfig;
import org.acme.promptversion.HashedPromptVersions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The model and the audit entry never see a health term of the estimate.
 */
class EstimateHealthTermTest {

    private static final String ESTIMATE = "CARROSSERIE MARTIN - Lyon\n"
            + "Seat cleaning, driver bleeding after the accident 80.00\nTOTAL: 100.00 EUR";

    private static final EstimateAnswer ANSWER = new EstimateAnswer("Carrosserie Martin", "AB-123-CD", "EUR",
            new BigDecimal("100.00"), List.of(new EstimateLineItem("Seat cleaning", new BigDecimal("100.00"))));

    private final ObjectMapper mapper = new ObjectMapper();
    private final RecordingAuditLog auditLog = new RecordingAuditLog();
    private final UUID claim = UUID.randomUUID();
    private final List<String> sent = new ArrayList<>();

    private EstimateExtractor extractor(boolean fails) {
        EstimateAgent agent = text -> {
            sent.add(text);
            if (fails) {
                throw new IllegalStateException("boom");
            }
            return ANSWER;
        };
        HealthRedactionConfig config = () -> List.of("bleeding");
        return new LlmEstimateExtractor(agent, TestLlmConfig.of(Duration.ofSeconds(5)), auditLog,
                new HashedPromptVersions(), mapper, new HealthTermRedactor(config));
    }

    private String audited() {
        return mapper.readTree(auditLog.entriesOf(claim.toString()).getFirst().details()).get("input").get("text")
                .asString();
    }

    @Test
    void ac1TheModelReceivesTheEstimateWithTheHealthTermRedacted() {
        extractor(false).extract(claim, ESTIMATE);

        assertThat(sent).containsExactly(ESTIMATE.replace("bleeding", "[redacted]"));
    }

    @Test
    void ac2TheAuditEntryHoldsTheRedactedInput() {
        extractor(false).extract(claim, ESTIMATE);

        assertThat(audited()).contains("driver [redacted] after").doesNotContain("bleeding");
    }

    @Test
    void ac3TheEntryOfAFailedCallHasNoHealthTerm() {
        assertThatThrownBy(() -> extractor(true).extract(claim, ESTIMATE))
                .isInstanceOf(EstimateExtractionException.class);

        assertThat(auditLog.entriesOf(claim.toString()).getFirst().details()).doesNotContain("bleeding");
        assertThat(audited()).contains("[redacted]");
    }

    @Test
    void ac4AnEstimateWithoutHealthTermReachesTheModelUnchanged() {
        String text = "CARROSSERIE MARTIN - Lyon\nWindscreen replacement 100.00\nTOTAL: 100.00 EUR";

        extractor(false).extract(claim, text);

        assertThat(sent).containsExactly(text);
        assertThat(audited()).isEqualTo(text);
    }
}
