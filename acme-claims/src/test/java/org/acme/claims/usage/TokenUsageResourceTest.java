package org.acme.claims.usage;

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

    private static String usage(int input, int output) {
        return "{\"model\":\"m\",\"tokenUsage\":{\"inputTokens\":" + input + ",\"outputTokens\":" + output + "}}";
    }

    @Test
    void returnsOneRowPerAgentSortedByName() {
        Instant from = windowStart();
        insert("FraudAgent", usage(100, 10), from.plusSeconds(1));
        insert("FraudAgent", usage(50, 5), from.plusSeconds(2));
        insert("DamageAgent", "{\"model\":\"m\"}", from.plusSeconds(3));

        var rows = given().queryParam("from", from.toString()).queryParam("to", from.plusSeconds(60).toString())
                .get("/usage/tokens").then().statusCode(200).extract().jsonPath();

        assertThat(rows.getList("agent")).containsExactly("DamageAgent", "FraudAgent");
        assertThat(rows.getList("calls", Integer.class)).containsExactly(1, 2);
        assertThat(rows.getList("inputTokens", Integer.class)).containsExactly(0, 150);
        assertThat(rows.getList("outputTokens", Integer.class)).containsExactly(0, 15);
        assertThat(rows.getList("callsWithoutUsage", Integer.class)).containsExactly(1, 0);
    }

    @Test
    void emptyWindowGivesAnEmptyList() {
        Instant from = windowStart();
        var rows = given().queryParam("from", from.toString()).queryParam("to", from.plusSeconds(60).toString())
                .get("/usage/tokens").then().statusCode(200).extract().jsonPath();
        assertThat(rows.getList("$")).isEmpty();
    }

    @Test
    void fromAfterToIsRejected() {
        Instant from = windowStart();
        given().queryParam("from", from.plusSeconds(60).toString()).queryParam("to", from.toString())
                .get("/usage/tokens").then().statusCode(400);
        given().queryParam("from", from.toString()).queryParam("to", from.toString())
                .get("/usage/tokens").then().statusCode(400);
    }

    @Test
    void aMissingParameterIsRejected() {
        given().queryParam("from", "2040-01-01T00:00:00Z").get("/usage/tokens").then().statusCode(400);
        given().queryParam("to", "2040-01-01T00:00:00Z").get("/usage/tokens").then().statusCode(400);
        given().get("/usage/tokens").then().statusCode(400);
    }

    @Test
    void aBadInstantIsRejected() {
        given().queryParam("from", "yesterday").queryParam("to", "2040-01-01T00:00:00Z")
                .get("/usage/tokens").then().statusCode(400);
    }
}
