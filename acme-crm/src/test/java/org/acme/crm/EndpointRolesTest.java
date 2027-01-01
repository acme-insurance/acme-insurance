package org.acme.crm;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.acme.crm.offer.HailOfferEntity;
import org.acme.crm.offer.HailOfferStatus;
import org.acme.crm.policy.ProductType;
import org.acme.identity.SecurityOnProfile;
import org.junit.jupiter.api.Test;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

@QuarkusTest
@TestProfile(SecurityOnProfile.class)
class EndpointRolesTest {

    private static final String INTERACTIONS = "/claims/" + UUID.randomUUID() + "/interactions";
    private static final String TASKS = "/retention-tasks";
    private static final String OFFERS = "/offers?status=PROPOSED";

    @Test
    void ac1AnAdjusterReadsInteractionsTasksAndOffers() {
        given(user("dupont")).get(INTERACTIONS).then().statusCode(200);
        given(user("dupont")).get(TASKS).then().statusCode(200);
        given(user("dupont")).get(OFFERS).then().statusCode(200);
    }

    @Test
    void ac2AnAdjusterDecidesAnOffer() {
        long id = storeProposed();

        decide(user("dupont"), id).then().statusCode(200);

        assertThat(statusOf(id)).isEqualTo(HailOfferStatus.APPROVED);
    }

    @Test
    void ac3ACustomerGets403AndTheOfferIsUnchanged() {
        long id = storeProposed();

        given(user("marie")).get(INTERACTIONS).then().statusCode(403);
        given(user("marie")).get(TASKS).then().statusCode(403);
        given(user("marie")).get(OFFERS).then().statusCode(403);
        decide(user("marie"), id).then().statusCode(403);

        assertThat(statusOf(id)).isEqualTo(HailOfferStatus.PROPOSED);
    }

    @Test
    void ac4WithoutCredentialsEveryEndpointAnswers401() {
        long id = storeProposed();

        given().get(INTERACTIONS).then().statusCode(401);
        given().get(TASKS).then().statusCode(401);
        given().get(OFFERS).then().statusCode(401);
        decide(given(), id).then().statusCode(401);

        assertThat(statusOf(id)).isEqualTo(HailOfferStatus.PROPOSED);
    }

    private static RequestSpecification user(String name) {
        return given().auth().preemptive().basic(name, "demo");
    }

    private static Response decide(RequestSpecification spec, long id) {
        return spec.contentType("application/json")
                .body(Map.of("outcome", "APPROVED", "salesRep", "Dupont", "reason", "Fits Marie"))
                .post("/offers/{id}/decision", id);
    }

    private static HailOfferStatus statusOf(long id) {
        return QuarkusTransaction.requiringNew().call(() -> ((HailOfferEntity) HailOfferEntity.findById(id)).status);
    }

    private static long storeProposed() {
        return QuarkusTransaction.requiringNew().call(() -> {
            HailOfferEntity entity = new HailOfferEntity();
            entity.claimId = UUID.randomUUID();
            entity.customerId = "C-1001";
            entity.policyNumber = "CAR-2024-0042";
            entity.text = "Add hail protection.";
            entity.rationale = "Hail claim approved.";
            entity.status = HailOfferStatus.PROPOSED;
            entity.productType = ProductType.CAR;
            entity.yearsAsCustomer = 2;
            entity.monthsBeforeRenewal = 3;
            entity.createdAt = Instant.parse("2020-01-01T00:00:00Z");
            entity.persist();
            return entity.id;
        });
    }
}
