package org.acme.claims.policy;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code GET /policies/freshness} reports the commit time and the lag of each read table.
 */
@QuarkusTest
class PolicyFreshnessTest {

    @Inject
    Clock clock;

    @AfterEach
    void clean() {
        QuarkusTransaction.requiringNew().run(() -> PolicyRow.deleteAll());
    }

    private static void seedPolicy(Instant commit, long lsn) {
        QuarkusTransaction.requiringNew().run(() -> {
            PolicyRow policy = new PolicyRow();
            policy.number = "FRESH-" + UUID.randomUUID();
            policy.customerId = "C-FRESH";
            policy.type = "CAR";
            policy.sourceLsn = lsn;
            policy.sourceTsMs = commit.toEpochMilli();
            policy.persist();
        });
    }

    private List<TableFreshness> read() {
        return List.of(given().when().get("/policies/freshness").then().statusCode(200).extract()
                .as(TableFreshness[].class));
    }

    private static TableFreshness table(List<TableFreshness> all, String name) {
        return all.stream().filter(entry -> entry.table().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void ac1ThePolicyTableReportsTheCommitTimeAndALagFromTheApplicationClock() {
        Instant commit = clock.instant().minusSeconds(90).truncatedTo(ChronoUnit.MILLIS);
        seedPolicy(commit.minusSeconds(60), 1);
        seedPolicy(commit, 2);

        Instant before = clock.instant();
        TableFreshness policy = table(read(), "policy");
        Instant after = clock.instant();

        assertThat(policy.lastChangeAt()).isEqualTo(commit);
        assertThat(policy.lagMillis()).isBetween(Math.max(0, before.toEpochMilli() - commit.toEpochMilli()),
                after.toEpochMilli() - commit.toEpochMilli());
    }

    @Test
    void ac1AllThreeTablesAreReported() {
        assertThat(read()).extracting(TableFreshness::table).containsExactly("customer", "policy", "coverage");
    }

    @Test
    void ac2ATableWithoutAppliedChangeHasNoTimeAndNoLag() {
        QuarkusTransaction.requiringNew().run(() -> PolicyRow.deleteAll());

        TableFreshness policy = table(read(), "policy");

        assertThat(policy.lastChangeAt()).isNull();
        assertThat(policy.lagMillis()).isNull();
    }
}
