package org.acme.claims.policy;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import org.acme.claims.assessment.ViewModeProfile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import jakarta.inject.Inject;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import java.time.LocalDate;

import static io.restassured.RestAssured.given;
import static org.acme.claims.policy.PolicyChangeMessages.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * With {@code acme.policy.source=view}, Claims is ready only once the three Policy read tables hold a row.
 */
@QuarkusTest
@TestProfile(ViewModeProfile.class)
class PolicyViewReadinessCheckTest {

    private static final Duration WAIT = Duration.ofSeconds(60);

    @Inject
    PolicyPartitionAssignments assignments;

    private void awaitAssigned() {
        await().atMost(WAIT).until(() -> assignments.topics().stream().allMatch(assignments::isAssigned));
    }

    private static String readiness(int expectedStatusCode, String field) {
        return given().when().get("/q/health/ready").then().statusCode(expectedStatusCode).extract()
                .path("checks.find { it.name == 'Policy read tables' }." + field);
    }

    @BeforeEach
    @AfterEach
    void clean() {
        QuarkusTransaction.requiringNew().run(() -> {
            CoverageRow.deleteAll();
            PolicyRow.deleteAll();
            CustomerRow.deleteAll();
        });
    }

    private static void seedCustomerAndPolicy() {
        QuarkusTransaction.requiringNew().run(() -> {
            CustomerRow customer = new CustomerRow();
            customer.customerId = "C-READY";
            customer.firstName = "Marie";
            customer.lastName = "Laurent";
            customer.customerSince = LocalDate.of(2014, 3, 1);
            customer.sourceLsn = 1;
            customer.persist();
            PolicyRow policy = new PolicyRow();
            policy.number = "CAR-READY";
            policy.customerId = "C-READY";
            policy.type = "CAR";
            policy.sourceLsn = 1;
            policy.persist();
        });
    }

    private static void seedCoverage() {
        QuarkusTransaction.requiringNew().run(() -> {
            CoverageRow row = new CoverageRow();
            row.policyNumber = "CAR-READY";
            row.name = "COMPREHENSIVE";
            row.since = LocalDate.of(2026, 10, 30);
            row.sourceLsn = 1;
            row.persist();
        });
    }

    @Test
    void claimsIsNotReadyWhileTheReadTablesAreEmpty() {
        assertThat(readiness(503, "status")).isEqualTo("DOWN");
    }

    @Test
    void claimsIsNotReadyWhileOneReadTableIsEmpty() {
        seedCustomerAndPolicy();

        assertThat(readiness(503, "data.policy")).isEqualTo("filled");
        assertThat(readiness(503, "data.coverage")).isEqualTo("empty");
    }

    @Test
    void claimsIsReadyOnceTheThreeReadTablesHoldARow() {
        seedCustomerAndPolicy();
        seedCoverage();
        awaitAssigned();

        assertThat(readiness(200, "status")).isEqualTo("UP");
    }

    @Test
    void ac1ClaimsIsNotReadyWhileAPolicyTopicPartitionIsNotAssigned() {
        seedCustomerAndPolicy();
        seedCoverage();
        awaitAssigned();
        // Dev Services create the topics with one partition.
        assignments.revoked(POLICY_TOPIC, List.of(0));
        try {
            assertThat(readiness(503, "status")).isEqualTo("DOWN");
        } finally {
            assignments.assigned(POLICY_TOPIC, List.of(0), 1);
        }

        assertThat(readiness(200, "status")).isEqualTo("UP");
    }

    @Test
    void ac2AChangeReachesTheReadTablesQuicklyOnceClaimsIsReady() {
        seedCustomerAndPolicy();
        seedCoverage();
        awaitAssigned();
        readiness(200, "status");
        String number = "FRESH-" + UUID.randomUUID();

        publish(POLICY_TOPIC, key(number), policy(number, "C-READY", 0, 5));

        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(QuarkusTransaction.requiringNew()
                        .call(() -> PolicyRow.findByNumber(number))).isPresent());
    }
}
