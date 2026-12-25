package org.acme.pricing.usage;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import org.acme.audit.AuditEntryEntity;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class AgentCallExportTest {

    @Test
    void theApplicationExposesTheAgentCallExport() {
        Instant from = Instant.parse("2040-01-01T00:00:00Z")
                .plusSeconds(Math.abs(UUID.randomUUID().getMostSignificantBits() % 1_000_000) * 100);
        QuarkusTransaction.requiringNew().run(() -> {
            AuditEntryEntity row = new AuditEntryEntity();
            row.subject = "subject-" + UUID.randomUUID();
            row.actor = "FraudAgent";
            row.action = "agent-call";
            row.details = "{\"output\":{\"level\":\"LOW\"}}";
            row.recordedAt = from.plusSeconds(1);
            row.persist();
        });

        var rows = given().queryParam("actor", "FraudAgent").queryParam("from", from.toString())
                .queryParam("to", from.plusSeconds(60).toString())
                .get("/audit/agent-calls").then().statusCode(200).extract().jsonPath();

        assertThat(rows.getList("details.output.level")).containsExactly("LOW");
    }
}
