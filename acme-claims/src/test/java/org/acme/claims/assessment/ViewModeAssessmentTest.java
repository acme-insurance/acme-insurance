package org.acme.claims.assessment;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.acme.api.claims.AuditEntryResponse;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.claims.ClaimCleanup;
import org.acme.claims.policy.CoverageRow;
import org.acme.claims.policy.CustomerRow;
import org.acme.claims.policy.PolicyRow;
import org.acme.claims.policy.PolicyService;
import org.acme.claims.policy.ViewPolicyService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Marie's claim assessed with {@code acme.policy.source=view}: the policy comes from the read tables.
 */
@QuarkusTest
@TestProfile(ViewModeProfile.class)
class ViewModeAssessmentTest {

    private static final long LSN = Long.MAX_VALUE / 2;

    private static final Instant COMMIT = Instant.parse("2026-11-20T08:15:30.123Z");

    @Inject
    PolicyService policies;

    @BeforeEach
    void clean() {
        ClaimCleanup.deleteAll();
    }

    @AfterEach
    void cleanAfter() {
        ClaimCleanup.deleteAll();
        deleteMarie();
    }

    private static void deleteMarie() {
        QuarkusTransaction.requiringNew().run(() -> {
            CoverageRow.delete("policyNumber", "CAR-2024-0042");
            PolicyRow.delete("number", "CAR-2024-0042");
            CustomerRow.delete("customerId", "C-1001");
        });
    }

    private static void seedMarie() {
        deleteMarie();
        QuarkusTransaction.requiringNew().run(() -> {
            CustomerRow customer = new CustomerRow();
            customer.customerId = "C-1001";
            customer.firstName = "Marie";
            customer.lastName = "Laurent";
            customer.customerSince = LocalDate.of(2014, 3, 1);
            customer.sourceLsn = LSN;
            customer.persist();
            PolicyRow policy = new PolicyRow();
            policy.number = "CAR-2024-0042";
            policy.customerId = "C-1001";
            policy.type = "CAR";
            policy.region = "FR-69";
            policy.startDate = LocalDate.of(2024, 5, 1);
            policy.endDate = LocalDate.of(2027, 4, 30);
            policy.deductible = 300;
            policy.coverLimit = 18000;
            policy.sourceLsn = LSN;
            policy.sourceTsMs = COMMIT.toEpochMilli();
            policy.persist();
            cover("THIRD_PARTY", LocalDate.of(2024, 5, 1));
            cover("COMPREHENSIVE", LocalDate.of(2026, 10, 30));
        });
    }

    private static void cover(String name, LocalDate since) {
        CoverageRow row = new CoverageRow();
        row.policyNumber = "CAR-2024-0042";
        row.name = name;
        row.since = since;
        row.sourceLsn = LSN;
        row.persist();
    }

    private static ClaimResponse read(UUID id) {
        return given().when().get("/claims/{id}", id).then().statusCode(200).extract().as(ClaimResponse.class);
    }

    @Test
    void ac4MarieClaimReachesAwaitingAdjusterWithThePolicyFromTheView() {
        seedMarie();
        assertThat(policies).isInstanceOf(ViewPolicyService.class);
        Map<String, Object> body = Map.of(
                "policyNumber", "CAR-2024-0042",
                "incidentDate", "2026-11-20",
                "incidentType", "HAIL",
                "description", "Hail damaged the roof, the hood and the windscreen",
                "documentIds", List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003"));
        UUID id = given().contentType(ContentType.JSON).body(body).when().post("/claims").as(ClaimResponse.class).id();

        await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(50)).untilAsserted(() ->
                assertThat(read(id).status()).isNotIn(ClaimStatus.REGISTERED, ClaimStatus.ASSESSING));

        ClaimResponse claim = read(id);
        assertThat(claim.status()).isEqualTo(ClaimStatus.AWAITING_ADJUSTER);
        assertThat(claim.proposal().coverage().covered()).isTrue();
        assertThat(claim.proposal().coverage().payableAmount()).isEqualByComparingTo(new BigDecimal("4800.00"));
    }

    @Test
    void ac3TheCoverageAuditEntryHoldsTheCommitTimeOfThePolicy() {
        seedMarie();
        Map<String, Object> body = Map.of(
                "policyNumber", "CAR-2024-0042",
                "incidentDate", "2026-11-20",
                "incidentType", "HAIL",
                "description", "Hail damaged the roof, the hood and the windscreen",
                "documentIds", List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003"));
        UUID id = given().contentType(ContentType.JSON).body(body).when().post("/claims").as(ClaimResponse.class).id();
        await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(50)).untilAsserted(() ->
                assertThat(read(id).status()).isNotIn(ClaimStatus.REGISTERED, ClaimStatus.ASSESSING));

        List<AuditEntryResponse> trail = List.of(given().when().get("/claims/{id}/audit", id).then().statusCode(200)
                .extract().as(AuditEntryResponse[].class));

        AuditEntryResponse coverage = trail.stream().filter(entry -> entry.action().equals("coverage")).findFirst()
                .orElseThrow();
        assertThat(coverage.details()).contains("\"policyCommitTime\":\"" + COMMIT + "\"");
    }
}
