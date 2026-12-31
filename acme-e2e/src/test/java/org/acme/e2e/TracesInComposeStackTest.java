package org.acme.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Marie's claim on the Compose stack with the trace receiver (ADR 0016). The model is a local fake server.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TracesInComposeStackTest {

    private static final String TRACE_API = "http://localhost:3200/api/traces/";

    private final ObjectMapper mapper = new ObjectMapper();
    private final MarieClaimDriver marie = new MarieClaimDriver();
    private FakeOpenAiServer model;

    @BeforeAll
    void startStack() {
        model = new FakeOpenAiServer();
        ComposeStack.up("http://host.docker.internal:" + model.port() + "/v1/");
    }

    @AfterAll
    void stopStack() {
        ComposeStack.down(getClass());
        model.close();
    }

    @Test
    void ac1TheTraceOfAnAuditEntryHasSpansOfClaimsPricingAndCrm() throws Exception {
        marie.register();
        marie.approve();
        await().atMost(Duration.ofMinutes(2)).pollInterval(Duration.ofSeconds(1)).ignoreExceptions()
                .untilAsserted(() -> assertThat(marie.outcomeSizes()).containsExactly(1, 1, 1));
        List<String> traceIds = marie.approvalTraceIds();
        assertThat(traceIds).isNotEmpty();

        // The receiver takes a few seconds to index a trace, and the applications export in batches.
        await().atMost(Duration.ofMinutes(2)).pollInterval(Duration.ofSeconds(2)).ignoreExceptions()
                .untilAsserted(() -> assertThat(traceIds).anySatisfy(id -> assertThat(services(id))
                        .contains("acme-claims", "acme-pricing", "acme-crm")));
    }

    /**
     * The {@code service.name} of every resource in the trace, empty when the receiver does not know the trace yet.
     */
    private Set<String> services(String traceId) throws Exception {
        var response = marie.get(TRACE_API + traceId);
        Set<String> names = new HashSet<>();
        if (response.statusCode() != 200) {
            return names;
        }
        JsonNode trace = mapper.readTree(response.body());
        for (JsonNode batch : trace.path("batches")) {
            for (JsonNode attribute : batch.path("resource").path("attributes")) {
                if ("service.name".equals(attribute.path("key").asString())) {
                    names.add(attribute.path("value").path("stringValue").asString());
                }
            }
        }
        return names;
    }
}
