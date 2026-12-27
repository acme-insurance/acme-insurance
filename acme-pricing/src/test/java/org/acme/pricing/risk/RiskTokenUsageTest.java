package org.acme.pricing.risk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.acme.api.claims.IncidentType;
import org.acme.agentcall.AgentCallException;
import org.acme.audit.AuditEntry;
import org.acme.audit.AuditLog;
import org.acme.pricing.llm.StubChatModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * The token usage in the details of the Pricing agent entry, on a stub chat model.
 */
@QuarkusTest
class RiskTokenUsageTest {

    private static final RiskFacts MARIE = new RiskFacts(IncidentType.HAIL, "FR-IDF", 12, new BigDecimal("48000.00"),
            1);

    @Inject
    RiskAgent agent;

    @Inject
    StubChatModel model;

    @Inject
    AuditLog auditLog;

    @Inject
    ObjectMapper mapper;

    private final String subject = "risk-tokens-" + UUID.randomUUID();

    @BeforeEach
    void programTheModel() {
        model.reset();
    }

    @AfterEach
    void resetModel() {
        model.reset();
    }

    private JsonNode details() {
        List<AuditEntry> entries = auditLog.entriesOf(subject);
        assertThat(entries).hasSize(1);
        assertThat(entries.getFirst().action()).isEqualTo("agent-call");
        return mapper.readTree(entries.getFirst().details());
    }

    @Test
    void ac1TheEntryHoldsTheTokensTheModelReported() {
        model.reportTokens(120, 30);

        agent.assess(subject, MARIE);

        JsonNode usage = details().get("tokenUsage");
        assertThat(usage.get("inputTokens").asInt()).isEqualTo(120);
        assertThat(usage.get("outputTokens").asInt()).isEqualTo(30);
    }

    @Test
    void ac3AModelThatReportsNoUsageLeavesNullTokens() {
        agent.assess(subject, MARIE);

        JsonNode details = details();
        assertThat(details.has("tokenUsage")).isTrue();
        assertThat(details.get("tokenUsage").isNull()).isTrue();
    }

    @Test
    void ac1AFailedCallStillHoldsTheTokensTheModelReportedBeforeTheFailure() {
        model.reportTokens(120, 30);
        model.answerWith(() -> "not a JSON answer");

        assertThatThrownBy(() -> agent.assess(subject, MARIE)).isInstanceOf(AgentCallException.class);

        JsonNode details = details();
        assertThat(details.get("output").has("failed")).isTrue();
        JsonNode usage = details.get("tokenUsage");
        int requests = model.requests().size();
        assertThat(requests).isGreaterThanOrEqualTo(1);
        assertThat(usage.get("inputTokens").asInt()).isEqualTo(120 * requests);
        assertThat(usage.get("outputTokens").asInt()).isEqualTo(30 * requests);
    }
}
