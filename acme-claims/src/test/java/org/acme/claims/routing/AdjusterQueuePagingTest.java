package org.acme.claims.routing;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.AdjusterClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.claims.AdjusterQueueConfig;
import org.acme.claims.ClaimEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pages of the adjuster queue stay full when a claim without a stored proposal is skipped.
 */
@QuarkusTest
@TestProfile(AdjusterQueuePagingProfile.class)
class AdjusterQueuePagingTest {

    private static final String PROPOSAL = """
            {"estimate":{"garageName":"Garage Dupont","vehiclePlate":"AB-123-CD","lineItems":[],"total":1200.00,
            "currency":"EUR","consistent":true,"rationale":"Totals match"},
            "damage":{"damageType":"HAIL","severity":"MEDIUM","affectedParts":["roof"],
            "consistentWithDescription":true,"rationale":"Matches the description"},
            "coverage":{"covered":true,"payableAmount":1000.00,"deductible":200.00,"rationale":"Hail is covered"}}
            """;

    @Inject
    AdjusterQueueConfig config;

    @BeforeEach
    @AfterEach
    void clean() {
        QuarkusTransaction.requiringNew().run(() ->
                ClaimEntity.<ClaimEntity>listAll().forEach(ClaimEntity::delete));
    }

    private static UUID store(Instant registeredAt, String proposalJson) {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "POL-123";
            claim.registeredAt = registeredAt;
            claim.incidentDate = LocalDate.now().minusDays(2);
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail dented the roof of my car";
            claim.status = ClaimStatus.AWAITING_ADJUSTER;
            claim.proposalJson = proposalJson;
            claim.routingReasons = List.of("amount above 2,000.00 EUR");
            claim.persist();
            return claim.id;
        });
    }

    private static List<UUID> page(int page) {
        return List.of(given().queryParam("page", page).when().get("/adjuster/claims").then().statusCode(200)
                .extract().as(AdjusterClaimResponse[].class)).stream().map(AdjusterClaimResponse::id).toList();
    }

    /**
     * Stores a skipped claim first, then {@code listable} claims with a proposal, oldest first.
     */
    private List<UUID> storeSkippedThenListable(int listable) {
        Instant start = Instant.parse("2026-01-01T00:00:00Z");
        store(start, null);
        List<UUID> ids = new ArrayList<>();
        for (int i = 1; i <= listable; i++) {
            ids.add(store(start.plusSeconds(i), PROPOSAL));
        }
        return ids;
    }

    @Test
    void firstPageIsFullWhenAClaimIsSkippedOnIt() {
        int size = config.adjusterPageSize();
        storeSkippedThenListable(size + 5);

        assertThat(page(0)).hasSize(size);
    }

    @Test
    void everyListableClaimAppearsExactlyOnceAcrossPages() {
        int size = config.adjusterPageSize();
        List<UUID> expected = storeSkippedThenListable(size + 5);

        List<UUID> all = new ArrayList<>();
        for (int p = 0; p < 5; p++) {
            all.addAll(page(p));
        }

        assertThat(all).containsExactlyElementsOf(expected);
    }

    @Test
    void withoutSkippedClaimPagesAreUnchanged() {
        int size = config.adjusterPageSize();
        Instant start = Instant.parse("2026-01-01T00:00:00Z");
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < size + 3; i++) {
            ids.add(store(start.plusSeconds(i), PROPOSAL));
        }

        assertThat(page(0)).containsExactlyElementsOf(ids.subList(0, size));
        assertThat(page(1)).containsExactlyElementsOf(ids.subList(size, 2 * size));
        assertThat(page(2)).containsExactlyElementsOf(ids.subList(2 * size, size + 3));
    }

    private List<UUID> storeListable(int count) {
        Instant start = Instant.parse("2026-01-01T00:00:00Z");
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ids.add(store(start.plusSeconds(i), PROPOSAL));
        }
        return ids;
    }

    @Test
    void withoutPageTheFirstPageIsListedOldestFirst() {
        int size = config.adjusterPageSize();
        List<UUID> ids = storeListable(size + 1);

        List<UUID> unpaged = List.of(given().when().get("/adjuster/claims").then().statusCode(200)
                .extract().as(AdjusterClaimResponse[].class)).stream().map(AdjusterClaimResponse::id).toList();

        assertThat(unpaged).containsExactlyElementsOf(ids.subList(0, size));
    }

    @Test
    void theQueueIsOrderedByRegisteredAtThenByIdWhateverTheInsertionOrder() {
        int size = config.adjusterPageSize();
        Instant base = Instant.parse("2026-11-21T10:00:00Z");
        UUID late = store(base.plusSeconds(60), PROPOSAL);
        List<UUID> tied = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            tied.add(store(base, PROPOSAL));
        }
        // The database compares UUIDs byte by byte, which is the order of their lowercase hex text.
        List<UUID> sortedTied = tied.stream().sorted(Comparator.comparing(UUID::toString)).toList();

        assertThat(page(0)).containsExactlyElementsOf(sortedTied);
        assertThat(page(1)).containsExactly(late);
    }

    @Test
    void pageOneIsTheSecondPage() {
        int size = config.adjusterPageSize();
        List<UUID> ids = storeListable(size + 1);

        assertThat(page(1)).containsExactly(ids.get(size));
    }

    @Test
    void aPagePastTheLastPageIsEmpty() {
        storeListable(config.adjusterPageSize() + 1);

        assertThat(page(2)).isEmpty();
    }

    @Test
    void aVeryLargePageIsEmpty() {
        storeListable(config.adjusterPageSize() + 1);

        assertThat(page(999999999)).isEmpty();
    }

    @Test
    void noClaimAwaitingGivesAnEmptyList() {
        assertThat(page(0)).isEmpty();
    }

    @Test
    void aNegativePageIsRejected() {
        given().when().get("/adjuster/claims?page=-1").then().statusCode(400);
    }

    @Test
    void aNonNumericPageIsRejected() {
        given().when().get("/adjuster/claims?page=abc").then().statusCode(400);
    }
}
