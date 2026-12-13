package org.acme.claims.routing;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import org.acme.api.claims.AdjusterClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.claims.ClaimEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The adjuster queue skips a claim that awaits an adjuster but has no stored proposal.
 */
@QuarkusTest
class AdjusterQueueMissingProposalTest {

    private static final String PROPOSAL = """
            {"estimate":{"garageName":"Garage Dupont","vehiclePlate":"AB-123-CD","lineItems":[],"total":1200.00,
            "currency":"EUR","consistent":true,"rationale":"Totals match"},
            "damage":{"damageType":"HAIL","severity":"MEDIUM","affectedParts":["roof"],
            "consistentWithDescription":true,"rationale":"Matches the description"},
            "coverage":{"covered":true,"payableAmount":1000.00,"deductible":200.00,"rationale":"Hail is covered"}}
            """;

    @BeforeEach
    @AfterEach
    void clean() {
        QuarkusTransaction.requiringNew().run(() ->
                ClaimEntity.<ClaimEntity>listAll().forEach(ClaimEntity::delete));
    }

    private static UUID storeAwaitingAdjuster(String proposalJson) {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "POL-123";
            claim.registeredAt = Instant.now();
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

    private static List<AdjusterClaimResponse> queue() {
        return List.of(given().when().get("/adjuster/claims").then().statusCode(200)
                .extract().as(AdjusterClaimResponse[].class));
    }

    @Test
    void aClaimWithoutProposalIsNotListed() {
        storeAwaitingAdjuster(null);

        assertThat(queue()).isEmpty();
    }

    @Test
    void aClaimWithProposalIsListedNextToOneWithout() {
        storeAwaitingAdjuster(null);
        UUID withProposal = storeAwaitingAdjuster(PROPOSAL);

        assertThat(queue()).extracting(AdjusterClaimResponse::id).containsExactly(withProposal);
    }
}
