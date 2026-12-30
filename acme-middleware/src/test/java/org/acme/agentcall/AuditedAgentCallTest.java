package org.acme.agentcall;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.acme.audit.AuditEntry;
import org.acme.audit.AuditProfile;
import org.acme.audit.FailingAuditLog;
import org.acme.llm.StubChatModel;
import org.acme.promptversion.PromptVersions;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Scope;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@QuarkusTest
@TestProfile(AuditProfile.class)
class AuditedAgentCallTest {

    @Inject
    TestAgent agent;
    @Inject
    StubChatModel model;
    @Inject
    FailingAuditLog auditLog;
    @Inject
    PromptVersions promptVersions;
    @Inject
    ObjectMapper mapper;
    @Inject
    Tracer tracer;

    @BeforeEach
    void setUp() {
        model.reset();
        model.requestedModel("gpt-4o-mini");
        model.servedModel("gpt-4o-mini-2024-07-18");
        model.reportTokens(11, 7);
        auditLog.reset();
    }

    @AfterAll
    static void releaseModel() {
        io.quarkus.arc.Arc.container().instance(StubChatModel.class).get().release();
    }

    private JsonNode onlyEntry(String subject) throws Exception {
        List<AuditEntry> entries = auditLog.entriesOf(subject);
        assertThat(entries).hasSize(1);
        assertThat(entries.getFirst().actor()).isEqualTo("TestAgent");
        assertThat(entries.getFirst().action()).isEqualTo("agent-call");
        return mapper.readTree(entries.getFirst().details());
    }

    @Test
    void ac1RecordsTheCallWithTheFieldsOfAdr0014() throws Exception {
        String subject = UUID.randomUUID().toString();

        TestAnswer answer = agent.repeat(subject, "hello");

        assertThat(answer.text()).isEqualTo("ok");
        JsonNode details = onlyEntry(subject);
        assertThat(details.get("model").asString()).isEqualTo("gpt-4o-mini");
        assertThat(details.get("servedModel").asString()).isEqualTo("gpt-4o-mini-2024-07-18");
        assertThat(details.get("promptVersion").asString()).isEqualTo(promptVersions.of(TestAgent.class));
        assertThat(details.get("input").asString()).isEqualTo("hello");
        assertThat(details.get("output").get("text").asString()).isEqualTo("ok");
        assertThat(details.get("durationMs").asLong()).isNotNegative();
        assertThat(details.get("tokenUsage").get("inputTokens").asInt()).isEqualTo(11);
        assertThat(details.get("tokenUsage").get("outputTokens").asInt()).isEqualTo(7);
        assertThat(details.has("traceId")).isTrue();
        assertThat(details.get("traceId").isNull()).isTrue();
    }

    @Test
    void ac2ARecordsAFailedModelWithAFixedReason() throws Exception {
        String subject = UUID.randomUUID().toString();
        model.fail();

        assertThatThrownBy(() -> agent.repeat(subject, "hello")).isInstanceOf(AgentCallException.class);

        JsonNode details = onlyEntry(subject);
        assertThat(details.get("output").get("failed").asString())
                .isEqualTo(AuditedAgentCallInterceptor.FAILED_REASON);
        assertThat(details.toString()).doesNotContain("model secret message");
    }

    @Test
    void ac2BRecordsACallThatTimesOut() throws Exception {
        String subject = UUID.randomUUID().toString();
        model.block();

        assertThatThrownBy(() -> agent.repeat(subject, "hello")).isInstanceOf(AgentCallException.class)
                .hasMessage(AuditedAgentCallInterceptor.CALL_FAILED).hasMessageNotContaining("model secret");

        JsonNode details = onlyEntry(subject);
        assertThat(details.get("output").get("failed").asString())
                .isEqualTo(AuditedAgentCallInterceptor.FAILED_REASON);
        assertThat(details.toString()).doesNotContain("model secret").doesNotContain("interrupted");
    }

    @Test
    void ac3AFailingAuditLogRaisesAnExceptionWithoutTheirMessages() {
        String subject = UUID.randomUUID().toString();
        auditLog.failOnWrite();

        assertThatThrownBy(() -> agent.repeat(subject, "hello")).isInstanceOf(AgentCallException.class)
                .hasMessageNotContaining("audit log cannot write").hasNoCause();

        model.fail();
        assertThatThrownBy(() -> agent.repeat(subject, "hello")).isInstanceOf(AgentCallException.class)
                .hasMessageNotContaining("audit log cannot write").hasMessageNotContaining("model secret")
                .hasNoCause();
    }

    @Test
    void ac4ANotAuditedParameterAndTheSubjectStayOutOfTheEntryAndTheRequest() throws Exception {
        String subject = UUID.randomUUID().toString();

        agent.repeatWithPhoto(subject, "hello", "photo-bytes");

        JsonNode details = onlyEntry(subject);
        assertThat(details.get("input").asString()).isEqualTo("hello");
        assertThat(details.toString()).doesNotContain("photo-bytes").doesNotContain(subject);
        assertThat(model.requests().getLast().messages().toString()).doesNotContain(subject);
    }

    @Test
    void ac5RecordsTheRequestedModelAndTheServedModel() throws Exception {
        String subject = UUID.randomUUID().toString();
        model.servedModel("gpt-4o-mini-2024-07-18");

        agent.repeat(subject, "hello");

        JsonNode details = onlyEntry(subject);
        assertThat(details.get("model").asString()).isEqualTo("gpt-4o-mini");
        assertThat(details.get("servedModel").asString()).isEqualTo("gpt-4o-mini-2024-07-18");
    }

    @Test
    void ac1SeveralRecordedParametersAreRecordedByJavaName() throws Exception {
        String subject = UUID.randomUUID().toString();

        agent.repeatWithNote(subject, "hello", "a note");

        JsonNode input = onlyEntry(subject).get("input");
        assertThat(input.get("text").asString()).isEqualTo("hello");
        assertThat(input.get("note").asString()).isEqualTo("a note");
    }

    @Test
    void ac1RecordsTheIdOfTheTraceOfTheCall() throws Exception {
        String subject = UUID.randomUUID().toString();
        Span span = tracer.spanBuilder("test-call").startSpan();
        try (Scope ignored = span.makeCurrent()) {
            agent.repeat(subject, "hello");
        } finally {
            span.end();
        }

        JsonNode details = onlyEntry(subject);
        assertThat(span.getSpanContext().isValid()).isTrue();
        assertThat(details.get("traceId").asString()).isEqualTo(span.getSpanContext().getTraceId());
    }
}
