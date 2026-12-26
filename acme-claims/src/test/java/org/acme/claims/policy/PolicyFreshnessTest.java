package org.acme.claims.policy;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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

    @Inject
    PolicyChanges changes;

    // Also before each test: other classes share the database and leave rows and progress behind.
    @BeforeEach
    @AfterEach
    void clean() {
        QuarkusTransaction.requiringNew().run(() -> {
            PolicyRow.deleteAll();
            CoverageRow.deleteAll();
            CustomerRow.deleteAll();
            TableProgress.deleteAll();
        });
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
        TableFreshness policy = table(read(), "policy");

        assertThat(policy.lastChangeAt()).isNull();
        assertThat(policy.lagMillis()).isNull();
    }

    private static String policyJson(String number, long lsn, long tsMs, boolean deleted) {
        return """
                {"number":"%s","customer_id":"C-FRESH","type":"CAR","region":"FR-69","start_date":0,"end_date":0,
                "deductible":0,"limit":0,"source_lsn":%d,"source_ts_ms":%d,"__deleted":"%s"}"""
                .formatted(number, lsn, tsMs, deleted);
    }

    private void applyPolicy(String number, long lsn, long tsMs, boolean deleted) {
        changes.applyPolicy(PolicyChangeMessages.key(number), policyJson(number, lsn, tsMs, deleted));
    }

    @Test
    void ac1ADeleteOfTheNewerRowMovesThePolicyCommitTime() {
        applyPolicy("FRESH-A", 10, 1_000_000, false);
        applyPolicy("FRESH-B", 20, 2_000_000, false);

        applyPolicy("FRESH-B", 30, 3_000_000, true);

        assertThat(table(read(), "policy").lastChangeAt()).isEqualTo(Instant.ofEpochMilli(3_000_000));
    }

    @Test
    void ac2TheSameDeleteDeliveredAgainChangesNothing() {
        applyPolicy("FRESH-A", 10, 1_000_000, false);
        applyPolicy("FRESH-A", 30, 3_000_000, true);

        applyPolicy("FRESH-A", 30, 9_000_000, true);

        assertThat(table(read(), "policy").lastChangeAt()).isEqualTo(Instant.ofEpochMilli(3_000_000));
    }

    @Test
    void ac3ATableWhoseLastRowWasDeletedStillHasTheTimeAndALag() {
        applyPolicy("FRESH-A", 10, 1_000_000, false);
        applyPolicy("FRESH-A", 30, 3_000_000, true);

        TableFreshness policy = table(read(), "policy");

        assertThat(policy.lastChangeAt()).isEqualTo(Instant.ofEpochMilli(3_000_000));
        assertThat(policy.lagMillis()).isNotNull().isPositive();
    }

    @Test
    void ac5ADeleteOfACoverageRowMovesTheCoverageCommitTime() {
        changes.applyCoverage(PolicyChangeMessages.coverageKey("FRESH-A", "THEFT"),
                PolicyChangeMessages.coverage("FRESH-A", "THEFT", "2024-05-01", 10));
        changes.applyCoverage(PolicyChangeMessages.coverageKey("FRESH-A", "THEFT"), """
                {"policy_number":"FRESH-A","name":"THEFT","since":0,"source_lsn":20,"source_ts_ms":5000000,
                "__deleted":"true"}""");

        assertThat(table(read(), "coverage").lastChangeAt()).isEqualTo(Instant.ofEpochMilli(5_000_000));
    }

    @Test
    void ac5ADeleteOfACustomerRowMovesTheCustomerCommitTime() {
        changes.applyCustomer(PolicyChangeMessages.key("C-FRESH"),
                PolicyChangeMessages.customer("C-FRESH", "Ann", "Doe", 10));
        changes.applyCustomer(PolicyChangeMessages.key("C-FRESH"), """
                {"id":"C-FRESH","first_name":"","last_name":"","customer_since":0,"source_lsn":20,
                "source_ts_ms":6000000,"__deleted":"true"}""");

        assertThat(table(read(), "customer").lastChangeAt()).isEqualTo(Instant.ofEpochMilli(6_000_000));
    }

    @Test
    void ac6AnewerDeleteOfAnUnknownRowMovesThePositionAndAnOlderOneDoesNot() {
        applyPolicy("FRESH-A", 10, 1_000_000, false);

        applyPolicy("FRESH-UNKNOWN", 30, 3_000_000, true);
        assertThat(table(read(), "policy").lastChangeAt()).isEqualTo(Instant.ofEpochMilli(3_000_000));

        applyPolicy("FRESH-OTHER", 25, 8_000_000, true);
        applyPolicy("FRESH-OTHER", 30, 9_000_000, true);
        assertThat(table(read(), "policy").lastChangeAt()).isEqualTo(Instant.ofEpochMilli(3_000_000));
    }
}
