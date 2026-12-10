package org.acme.claims.routing;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.acme.api.claims.AdjusterClaimResponse;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.claims.ClaimEntity;
import org.acme.claims.assessment.StubCustomerViewAgent;
import org.acme.claims.assessment.StubDamageAssessor;
import org.acme.claims.assessment.StubEstimateExtractor;
import org.acme.claims.assessment.StubFraudScorer;
import org.acme.claims.assessment.StubPolicyService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@QuarkusTest
@TestProfile(AdjusterQueuePagingProfile.class)
class AdjusterQueuePagingTest {

    @Inject
    StubEstimateExtractor estimates;

    @Inject
    StubFraudScorer frauds;

    @Inject
    StubDamageAssessor damages;

    @Inject
    StubCustomerViewAgent customers;

    @Inject
    StubPolicyService policies;

    @BeforeEach
    @AfterEach
    void reset() {
        estimates.reset();
        frauds.reset();
        damages.reset();
        customers.reset();
        policies.reset();
        QuarkusTransaction.requiringNew().run(() ->
                ClaimEntity.<ClaimEntity>listAll().forEach(ClaimEntity::delete));
    }

    private static UUID registerAndAwaitAdjuster() {
        Map<String, Object> body = Map.of(
                "policyNumber", "CAR-2024-0042",
                "incidentDate", "2026-11-20",
                "incidentType", "HAIL",
                "description", "Hail damaged the roof, the hood and the windscreen",
                "documentIds", List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003"));
        UUID id = given().contentType(ContentType.JSON).body(body).when().post("/claims").as(ClaimResponse.class).id();
        await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(50)).untilAsserted(() ->
                assertThat(given().when().get("/claims/{id}", id).as(ClaimResponse.class).status())
                        .isEqualTo(ClaimStatus.AWAITING_ADJUSTER));
        return id;
    }

    private static List<UUID> registerThree() {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            ids.add(registerAndAwaitAdjuster());
        }
        return ids;
    }

    private static List<UUID> page(String query) {
        return List.of(given().when().get("/adjuster/claims" + query).then().statusCode(200).extract()
                .as(AdjusterClaimResponse[].class)).stream().map(AdjusterClaimResponse::id).toList();
    }

    @Test
    void ac1AndAc2WithoutPageTheFirstPageIsListedOldestFirst() {
        List<UUID> ids = registerThree();

        assertThat(page("")).containsExactly(ids.get(0), ids.get(1));
    }

    @Test
    void ac1TheQueueIsOrderedByRegisteredAtThenByIdWhateverTheInsertionOrder() {
        List<UUID> ids = registerThree();
        Instant base = Instant.parse("2026-11-21T10:00:00Z");
        QuarkusTransaction.requiringNew().run(() -> {
            ClaimEntity.<ClaimEntity>findById(ids.get(0)).registeredAt = base.plusSeconds(60);
            ClaimEntity.<ClaimEntity>findById(ids.get(1)).registeredAt = base;
            ClaimEntity.<ClaimEntity>findById(ids.get(2)).registeredAt = base;
        });
        // The database compares UUIDs byte by byte, which is the order of their lowercase hex text.
        List<UUID> tied = ids.subList(1, 3).stream().sorted(Comparator.comparing(UUID::toString)).toList();

        assertThat(page("")).containsExactly(tied.get(0), tied.get(1));
        assertThat(page("?page=1")).containsExactly(ids.get(0));
    }

    @Test
    void ac3PageOneIsTheSecondPage() {
        List<UUID> ids = registerThree();

        assertThat(page("?page=1")).containsExactly(ids.get(2));
    }

    @Test
    void ac4APagePastTheLastPageIsEmpty() {
        registerThree();

        assertThat(page("?page=2")).isEmpty();
    }

    @Test
    void ac4AVeryLargePageIsEmpty() {
        registerThree();

        assertThat(page("?page=999999999")).isEmpty();
    }

    @Test
    void ac4NoClaimAwaitingGivesAnEmptyList() {
        assertThat(page("")).isEmpty();
    }

    @Test
    void ac5ANegativePageIsRejected() {
        given().when().get("/adjuster/claims?page=-1").then().statusCode(400);
    }

    @Test
    void ac5ANonNumericPageIsRejected() {
        given().when().get("/adjuster/claims?page=abc").then().statusCode(400);
    }
}
