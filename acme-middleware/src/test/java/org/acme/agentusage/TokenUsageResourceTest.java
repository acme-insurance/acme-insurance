package org.acme.agentusage;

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
        return usage("m", input, output);
    }

    private static String usage(String model, int input, int output) {
        return "{\"model\":\"" + model + "\",\"tokenUsage\":{\"inputTokens\":" + input + ",\"outputTokens\":" + output + "}}";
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
    void ac1TheCostIsComputedFromThePriceOfTheModel() {
        Instant from = windowStart();
        insert("FraudAgent", usage("gpt-4o-mini", 1_000_000, 500_000), from.plusSeconds(1));

        var rows = given().queryParam("from", from.toString()).queryParam("to", from.plusSeconds(60).toString())
                .get("/usage/tokens").then().statusCode(200).extract().jsonPath();

        assertThat(rows.getList("agent")).containsExactly("FraudAgent");
        assertThat(rows.getList("model")).containsExactly("gpt-4o-mini");
        assertThat(rows.getList("costEur", java.math.BigDecimal.class)).hasSize(1).first()
                .satisfies(cost -> assertThat(cost).isEqualByComparingTo("2.00"));
    }

    @Test
    void ac1TheCostIsRoundedToSixDecimals() {
        Instant from = windowStart();
        insert("FraudAgent", usage("gpt-4o-mini", 1_234_567, 1), from.plusSeconds(1));

        var rows = given().queryParam("from", from.toString()).queryParam("to", from.plusSeconds(60).toString())
                .get("/usage/tokens").then().statusCode(200).extract().jsonPath();

        assertThat(rows.getList("costEur", java.math.BigDecimal.class).getFirst()).isEqualByComparingTo("1.234569");
    }

    @Test
    void ac1ASmallCallHasACostAboveZero() {
        Instant from = windowStart();
        insert("FraudAgent", usage("gpt-4o-mini", 1000, 500), from.plusSeconds(1));

        var rows = given().queryParam("from", from.toString()).queryParam("to", from.plusSeconds(60).toString())
                .get("/usage/tokens").then().statusCode(200).extract().jsonPath();

        assertThat(rows.getList("costEur", java.math.BigDecimal.class).getFirst()).isEqualByComparingTo("0.002");
    }

    @Test
    void ac2OneAgentOnTwoModelsGivesOneRowPerModelWithItsOwnTokens() {
        Instant from = windowStart();
        insert("FraudAgent", usage("gpt-4o-mini", 100, 10), from.plusSeconds(1));
        insert("FraudAgent", usage("other-model", 7, 3), from.plusSeconds(2));

        var rows = given().queryParam("from", from.toString()).queryParam("to", from.plusSeconds(60).toString())
                .get("/usage/tokens").then().statusCode(200).extract().jsonPath();

        assertThat(rows.getList("model")).containsExactly("gpt-4o-mini", "other-model");
        assertThat(rows.getList("inputTokens", Integer.class)).containsExactly(100, 7);
        assertThat(rows.getList("outputTokens", Integer.class)).containsExactly(10, 3);
    }

    @Test
    void ac3AModelWithoutPriceHasANullCostAndItsTokens() {
        Instant from = windowStart();
        insert("FraudAgent", usage("unpriced-model", 100, 10), from.plusSeconds(1));

        var rows = given().queryParam("from", from.toString()).queryParam("to", from.plusSeconds(60).toString())
                .get("/usage/tokens").then().statusCode(200).extract().jsonPath();

        assertThat(rows.getList("costEur")).hasSize(1).containsOnlyNulls();
        assertThat(rows.getList("inputTokens", Integer.class)).containsExactly(100);
        assertThat(rows.getList("outputTokens", Integer.class)).containsExactly(10);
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
