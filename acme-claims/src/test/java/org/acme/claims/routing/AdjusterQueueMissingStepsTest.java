package org.acme.claims.routing;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import org.acme.api.claims.AdjusterClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.FraudLevel;
import org.acme.api.claims.IncidentType;
import org.acme.api.claims.ValueTier;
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
 * The adjuster queue lists a claim whose stored proposal has no fraud or no customer step.
 */
@QuarkusTest
class AdjusterQueueMissingStepsTest {

    private static final String HEAD = """
            "estimate":{"garageName":"Garage Dupont","vehiclePlate":"AB-123-CD","lineItems":[],"total":1200.00,
            "currency":"EUR","consistent":true,"rationale":"Totals match"},
            "damage":{"damageType":"HAIL","severity":"MEDIUM","affectedParts":["roof"],
            "consistentWithDescription":true,"rationale":"Matches the description"},
            "coverage":{"covered":true,"payableAmount":1000.00,"deductible":200.00,"rationale":"Hail is covered"}
            """;

    private static final String FRAUD = """
            "fraud":{"level":"MEDIUM","signals":[],"rationale":"One signal"}
            """;

    private static final String CUSTOMER = """
            "customer":{"productsHeld":["CAR"],"tenureYears":4,"valueTier":"HIGH","retentionRisk":"LOW",
            "summary":"Loyal customer"}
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

    private static AdjusterClaimResponse onlyClaimInQueue(UUID id) {
        List<AdjusterClaimResponse> claims = List.of(given().when().get("/adjuster/claims").then().statusCode(200)
                .extract().as(AdjusterClaimResponse[].class));
        assertThat(claims).hasSize(1);
        assertThat(claims.getFirst().id()).isEqualTo(id);
        return claims.getFirst();
    }

    @Test
    void aProposalWithoutFraudIsListedWithANullFraudLevel() {
        UUID id = storeAwaitingAdjuster("{" + HEAD + "," + CUSTOMER + "}");

        AdjusterClaimResponse claim = onlyClaimInQueue(id);

        assertThat(claim.fraudLevel()).isNull();
        assertThat(claim.valueTier()).isEqualTo(ValueTier.HIGH);
    }

    @Test
    void aProposalWithoutCustomerIsListedWithANullValueTier() {
        UUID id = storeAwaitingAdjuster("{" + HEAD + "," + FRAUD + "}");

        AdjusterClaimResponse claim = onlyClaimInQueue(id);

        assertThat(claim.valueTier()).isNull();
        assertThat(claim.fraudLevel()).isEqualTo(FraudLevel.MEDIUM);
    }

    @Test
    void aProposalWithFraudAndCustomerIsListedWithTheStoredValues() {
        UUID id = storeAwaitingAdjuster("{" + HEAD + "," + FRAUD + "," + CUSTOMER + "}");

        AdjusterClaimResponse claim = onlyClaimInQueue(id);

        assertThat(claim.fraudLevel()).isEqualTo(FraudLevel.MEDIUM);
        assertThat(claim.valueTier()).isEqualTo(ValueTier.HIGH);
        assertThat(claim.payableAmount()).isEqualByComparingTo("1000.00");
    }

    @Test
    void aHighFraudClaimIsListedWithTheJsonStringHigh() {
        UUID id = storeAwaitingAdjuster("{" + HEAD + "," + FRAUD.replace("MEDIUM", "HIGH") + "," + CUSTOMER + "}");

        String json = given().when().get("/adjuster/claims").then().statusCode(200).extract().asString();
        assertThat(json).contains("\"fraudLevel\":\"HIGH\"");
        assertThat(onlyClaimInQueue(id).fraudLevel()).isEqualTo(FraudLevel.HIGH);
    }
}
