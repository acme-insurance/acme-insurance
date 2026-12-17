package org.acme.claims;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.claims.assessment.AssessmentProfile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code GET /claims}: newest first, filtered by status, paged, with a page size of two.
 */
@QuarkusTest
@TestProfile(ClaimListTest.PageOfTwoProfile.class)
class ClaimListTest {

    /**
     * The assessment doubles, with a list page size of two claims.
     */
    public static class PageOfTwoProfile extends AssessmentProfile {

        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("acme.claims.list-page-size", "2");
        }
    }

    private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");

    @BeforeEach
    @AfterEach
    void clean() {
        ClaimCleanup.deleteAll();
    }

    private static UUID store(int minute, ClaimStatus status) {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "POL-123";
            claim.registeredAt = START.plusSeconds(60L * minute);
            claim.incidentDate = LocalDate.now().minusDays(2);
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail dented the roof of my car";
            claim.status = status;
            claim.persist();
            return claim.id;
        });
    }

    private static List<UUID> ids(String query) {
        return List.of(given().when().get("/claims" + query).then().statusCode(200)
                .extract().as(ClaimResponse[].class)).stream().map(ClaimResponse::id).toList();
    }

    @Test
    void ac1ThreeClaimsAreReturnedNewestRegistrationFirst() {
        UUID a = store(1, ClaimStatus.REGISTERED);
        UUID b = store(2, ClaimStatus.REGISTERED);
        UUID c = store(3, ClaimStatus.REGISTERED);

        assertThat(ids("")).containsExactly(c, b);
        assertThat(ids("?page=1")).containsExactly(a);
    }

    @Test
    void ac1ClaimsRegisteredAtTheSameInstantAreOrderedById() {
        UUID a = store(1, ClaimStatus.REGISTERED);
        UUID b = store(1, ClaimStatus.REGISTERED);

        List<UUID> byId = List.of(a, b).stream().sorted(java.util.Comparator.comparing(UUID::toString)).toList();

        assertThat(ids("")).containsExactlyElementsOf(byId);
    }

    @Test
    void ac2StatusFiltersTheClaims() {
        UUID awaiting = store(1, ClaimStatus.AWAITING_ADJUSTER);
        store(2, ClaimStatus.APPROVED);
        UUID awaiting2 = store(3, ClaimStatus.AWAITING_ADJUSTER);

        assertThat(ids("?status=AWAITING_ADJUSTER")).containsExactly(awaiting2, awaiting);
    }

    @Test
    void ac3PageOneIsTheSecondPage() {
        UUID oldest = store(1, ClaimStatus.REGISTERED);
        store(2, ClaimStatus.REGISTERED);
        store(3, ClaimStatus.REGISTERED);

        assertThat(ids("?page=1")).containsExactly(oldest);
        assertThat(ids("?page=2")).isEmpty();
    }

    @Test
    void ac3ANegativePageIsRejected() {
        given().when().get("/claims?page=-1").then().statusCode(400);
    }

    @Test
    void ac3AnUnknownStatusIsRejected() {
        given().when().get("/claims?status=UNKNOWN").then().statusCode(400);
    }

    @Test
    void ac4NoClaimsGiveAnEmptyJsonArray() {
        assertThat(given().when().get("/claims").then().statusCode(200).extract().asString().strip())
                .isEqualTo("[]");
    }
}
