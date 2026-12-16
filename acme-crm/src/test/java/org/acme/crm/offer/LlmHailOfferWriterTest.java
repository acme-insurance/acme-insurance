package org.acme.crm.offer;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.audit.AuditEntry;
import org.acme.audit.AuditLog;
import org.acme.crm.policy.ProductType;
import org.acme.crm.llm.StubChatModel;
import org.acme.promptversion.PromptVersions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests the hail offer writer with a stub chat model and the real audit log.
 */
@QuarkusTest
@TestProfile(LlmHailOfferWriterTest.ShortTimeout.class)
class LlmHailOfferWriterTest {

    private static final String ANSWER = """
            {"text":"Stay with us: 10% off your home policy at renewal.",
             "rationale":"Seven years as a customer and renewal in two months."}
            """;

    private static final OfferFacts MARIE = new OfferFacts(ProductType.HOME, 7, 2);

    /**
     * Shortens the timeouts so the timeout test does not wait for the default.
     */
    public static class ShortTimeout implements QuarkusTestProfile {

        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("acme.llm.timeout", "300ms", "acme.llm.call-timeout", "1");
        }
    }

    @Inject
    HailOfferWriter writer;

    @Inject
    StubChatModel model;

    @Inject
    AuditLog auditLog;

    @Inject
    PromptVersions promptVersions;

    @Inject
    ObjectMapper mapper;

    private final String subject = "customer-" + UUID.randomUUID();

    @BeforeEach
    void resetModel() {
        model.reset();
    }

    @Test
    void ac1_returnsTheTextAndTheRationaleOfTheModel() {
        model.answerWith(() -> ANSWER);

        HailOffer offer = writer.write(MARIE, subject);

        assertThat(offer.text()).isEqualTo("Stay with us: 10% off your home policy at renewal.");
        assertThat(offer.rationale()).isNotBlank();
    }

    @Test
    void ac2_thePromptHoldsTheFactsAndNoNameNoIdentifierNoMedicalData() {
        model.answerWith(() -> ANSWER);

        writer.write(MARIE, subject);

        String prompt = String.join("\n", model.messages());
        assertThat(prompt).contains("HOME", "7", "2");
        assertThat(prompt).doesNotContain(subject).doesNotContainIgnoringCase("marie")
                .doesNotContainIgnoringCase("medical").doesNotContainIgnoringCase("health");
    }

    @Test
    void ac3_aCallIsRecordedWithModelPromptVersionInputAndOutput() throws Exception {
        model.answerWith(() -> ANSWER);

        HailOffer offer = writer.write(MARIE, subject);

        List<AuditEntry> entries = auditLog.entriesOf(subject);
        assertThat(entries).hasSize(1);
        assertThat(entries.getFirst().action()).isEqualTo("agent-call");
        assertThat(entries.getFirst().actor()).isEqualTo("OfferAgent");
        JsonNode details = mapper.readTree(entries.getFirst().details());
        assertThat(details.get("model").asString()).isEqualTo("gpt-4o-mini");
        assertThat(details.get("promptVersion").asString()).isEqualTo(promptVersions.of(OfferAgent.class));
        assertThat(details.get("input")).isEqualTo(mapper.readTree(mapper.writeValueAsString(MARIE)));
        assertThat(details.get("output")).isEqualTo(mapper.readTree(mapper.writeValueAsString(offer)));
    }

    @Test
    void ac4_aModelSlowerThanTheCallTimeoutFailsWithTheWritersExceptionAndIsRecorded() {
        model.answerWith(() -> {
            try {
                Thread.sleep(5_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return ANSWER;
        });

        assertThatThrownBy(() -> writer.write(MARIE, subject)).isInstanceOf(HailOfferException.class);

        List<AuditEntry> entries = auditLog.entriesOf(subject);
        assertThat(entries).hasSize(1);
        assertThat(entries.getFirst().action()).isEqualTo("agent-call");
        assertThat(entries.getFirst().details()).contains("failed");
    }
}
