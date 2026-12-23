package org.acme.crm.usage;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import org.acme.audit.AuditEntryEntity;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class TokenUsageResourceTest {

    private static final Instant BASE = Instant.parse("2040-01-01T00:00:00Z");

    private static Instant windowStart() {
        return BASE.plusSeconds(Math.abs(UUID.randomUUID().getMostSignificantBits() % 1_000_000) * 100);
    }

    private static void insert(String actor, String details, Instant at) {
        QuarkusTransaction.requiringNew().run(() -> {
            AuditEntryEntity row = new AuditEntryEntity();
            row.subject = "subject-" + UUID.randomUUID();
            row.actor = actor;
            row.action = "agent-call";
            row.details = details;
            row.recordedAt = at;
            row.persist();
        });
    }

    @Test
    void ac2AnOfferAgentCallIsReportedWithItsTokens() {
        Instant from = windowStart();
        insert("OfferAgent", "{\"model\":\"m\",\"tokenUsage\":{\"inputTokens\":120,\"outputTokens\":30}}", from.plusSeconds(1));

        var rows = given().queryParam("from", from.toString()).queryParam("to", from.plusSeconds(60).toString())
                .get("/usage/tokens").then().statusCode(200).extract().jsonPath();

        assertThat(rows.getList("agent")).containsExactly("OfferAgent");
        assertThat(rows.getList("calls", Integer.class)).containsExactly(1);
        assertThat(rows.getList("inputTokens", Integer.class)).containsExactly(120);
        assertThat(rows.getList("outputTokens", Integer.class)).containsExactly(30);
        assertThat(rows.getList("callsWithoutUsage", Integer.class)).containsExactly(0);
    }

    @Test
    void aMissingParameterIsRejected() {
        given().get("/usage/tokens").then().statusCode(400);
    }
}
