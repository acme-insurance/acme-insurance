package org.acme.audit;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class AgentCallExportTest {

    private static final Instant BASE = Instant.parse("2041-01-01T00:00:00Z");

    private static Instant windowStart() {
        return BASE.plusSeconds(Math.abs(UUID.randomUUID().getMostSignificantBits() % 1_000_000) * 100);
    }

    private static void insert(String actor, String action, String details, Instant at) {
        QuarkusTransaction.requiringNew().run(() -> {
            AuditEntryEntity row = new AuditEntryEntity();
            row.subject = "subject-" + UUID.randomUUID();
            row.actor = actor;
            row.action = action;
            row.details = details;
            row.recordedAt = at;
            row.persist();
        });
    }

    private static JsonPath export(String actor, Instant from, Instant to, String limit) {
        var request = given().queryParam("actor", actor).queryParam("from", from.toString())
                .queryParam("to", to.toString());
        if (limit != null) {
            request = request.queryParam("limit", limit);
        }
        return request.get("/audit/agent-calls").then().statusCode(200).extract().jsonPath();
    }

    @Test
    void ac1ReturnsTheEntriesOfTheActorOldestFirstWithDetailsAsJson() {
        Instant from = windowStart();
        insert("FraudAgent", "agent-call", "{\"output\":{\"level\":\"LOW\"}}", from.plusSeconds(20));
        insert("DamageAgent", "agent-call", "{\"n\":0}", from.plusSeconds(15));
        insert("FraudAgent", "agent-call", "{\"output\":{\"level\":\"HIGH\"}}", from.plusSeconds(10));

        var rows = export("FraudAgent", from, from.plusSeconds(60), null);

        assertThat(rows.getList("details.output.level")).containsExactly("HIGH", "LOW");
        assertThat(rows.getList("actor")).containsOnly("FraudAgent");
        assertThat(rows.getList("recordedAt")).hasSize(2);
        assertThat(rows.getList("subject")).allMatch(s -> s.toString().startsWith("subject-"));
        assertThat(rows.getList("id", Long.class)).hasSize(2).doesNotContainNull();
    }

    @Test
    void ac2EntriesOutsideTheWindowOrOfAnotherActionAreNotReturned() {
        Instant from = windowStart();
        insert("FraudAgent", "agent-call", "{\"n\":0}", from.minusSeconds(1));
        insert("FraudAgent", "agent-call", "{\"n\":1}", from);
        insert("FraudAgent", "agent-call", "{\"n\":2}", from.plusSeconds(60));
        insert("FraudAgent", "decision", "{\"n\":3}", from.plusSeconds(5));

        var rows = export("FraudAgent", from, from.plusSeconds(60), null);

        assertThat(rows.getList("details.n", Integer.class)).containsExactly(1);
    }

    @Test
    void ac3LimitKeepsTheOldestEntries() {
        Instant from = windowStart();
        insert("FraudAgent", "agent-call", "{\"n\":3}", from.plusSeconds(3));
        insert("FraudAgent", "agent-call", "{\"n\":1}", from.plusSeconds(1));
        insert("FraudAgent", "agent-call", "{\"n\":2}", from.plusSeconds(2));

        var rows = export("FraudAgent", from, from.plusSeconds(60), "2");

        assertThat(rows.getList("details.n", Integer.class)).containsExactly(1, 2);
    }

    @Test
    void theMaximumLimitIsAccepted() {
        Instant from = windowStart();
        assertThat(export("FraudAgent", from, from.plusSeconds(60), "10000").getList("$")).isEmpty();
        assertThat(export("FraudAgent", from, from.plusSeconds(60), "1").getList("$")).isEmpty();
    }

    @Test
    void detailsThatAreNotJsonAreReturnedAsText() {
        Instant from = windowStart();
        insert("FraudAgent", "agent-call", "not json", from.plusSeconds(1));

        var rows = export("FraudAgent", from, from.plusSeconds(60), null);

        assertThat(rows.getList("details")).containsExactly("not json");
    }

    @Test
    void ac4AMissingParameterGives400() {
        String from = "2041-01-01T00:00:00Z";
        String to = "2041-01-02T00:00:00Z";
        given().queryParam("from", from).queryParam("to", to).get("/audit/agent-calls").then().statusCode(400);
        given().queryParam("actor", " ").queryParam("from", from).queryParam("to", to)
                .get("/audit/agent-calls").then().statusCode(400);
        given().queryParam("actor", "FraudAgent").queryParam("to", to).get("/audit/agent-calls").then().statusCode(400);
        given().queryParam("actor", "FraudAgent").queryParam("from", from).get("/audit/agent-calls")
                .then().statusCode(400);
    }

    @Test
    void ac4FromAfterToOrABadInstantGives400() {
        given().queryParam("actor", "FraudAgent").queryParam("from", "2041-01-02T00:00:00Z")
                .queryParam("to", "2041-01-01T00:00:00Z").get("/audit/agent-calls").then().statusCode(400);
        given().queryParam("actor", "FraudAgent").queryParam("from", "yesterday")
                .queryParam("to", "2041-01-01T00:00:00Z").get("/audit/agent-calls").then().statusCode(400);
    }

    @Test
    void ac4ABadLimitGives400() {
        for (String limit : new String[] {"0", "-1", "10001", "abc", "1.5", ""}) {
            given().queryParam("actor", "FraudAgent").queryParam("from", "2041-01-01T00:00:00Z")
                    .queryParam("to", "2041-01-02T00:00:00Z").queryParam("limit", limit)
                    .get("/audit/agent-calls").then().statusCode(400);
        }
    }
}
