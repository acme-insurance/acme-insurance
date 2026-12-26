package org.acme.claims.policy;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import org.acme.claims.assessment.ViewModeProfile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * With {@code acme.policy.source=view}, Claims is ready only once the three Policy read tables hold a row.
 */
@QuarkusTest
@TestProfile(ViewModeProfile.class)
class PolicyViewReadinessCheckTest {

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

        assertThat(readiness(200, "status")).isEqualTo("UP");
    }
}
