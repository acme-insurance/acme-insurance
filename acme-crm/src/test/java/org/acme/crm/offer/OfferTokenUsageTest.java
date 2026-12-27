package org.acme.crm.offer;

import java.util.List;
import java.util.UUID;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.agentcall.AgentCallException;
import org.acme.audit.AuditEntry;
import org.acme.audit.AuditLog;
import org.acme.crm.llm.StubChatModel;
import org.acme.crm.policy.ProductType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The token usage in the details of the CRM agent entry, on a stub chat model.
 */
@QuarkusTest
class OfferTokenUsageTest {

    private static final String ANSWER = """
            {"text":"Stay with us: 10% off your home policy at renewal.",
             "rationale":"Seven years as a customer and renewal in two months."}
            """;

    private static final OfferFacts MARIE = new OfferFacts(ProductType.HOME, 7, 2);

    @Inject
    OfferAgent agent;

    @Inject
    StubChatModel model;

    @Inject
    AuditLog auditLog;

    @Inject
    ObjectMapper mapper;

    private final String subject = "customer-" + UUID.randomUUID();

    @BeforeEach
    void programTheModel() {
        model.reset();
        model.answerWith(() -> ANSWER);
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
    void ac2TheEntryHoldsTheTokensTheModelReported() {
        model.reportTokens(120, 30);

        agent.write(subject, MARIE);

        JsonNode usage = details().get("tokenUsage");
        assertThat(usage.get("inputTokens").asInt()).isEqualTo(120);
        assertThat(usage.get("outputTokens").asInt()).isEqualTo(30);
    }

    @Test
    void ac3AModelThatReportsNoUsageLeavesNullTokens() {
        agent.write(subject, MARIE);

        JsonNode details = details();
        assertThat(details.has("tokenUsage")).isTrue();
        assertThat(details.get("tokenUsage").isNull()).isTrue();
    }

    @Test
    void ac2AFailedCallStillHoldsTheTokensOfEveryRequestBeforeTheFailure() {
        model.reportTokens(120, 30);
        model.answerWith(() -> "not a JSON answer");

        assertThatThrownBy(() -> agent.write(subject, MARIE)).isInstanceOf(AgentCallException.class);

        JsonNode details = details();
        assertThat(details.get("output").has("failed")).isTrue();
        JsonNode usage = details.get("tokenUsage");
        assertThat(usage.get("inputTokens").asInt()).isEqualTo(240);
        assertThat(usage.get("outputTokens").asInt()).isEqualTo(60);
    }
}
