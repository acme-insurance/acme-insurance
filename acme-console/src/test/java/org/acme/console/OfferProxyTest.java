package org.acme.console;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

@QuarkusTest
@WithTestResource(OfferStubUpstreams.class)
class OfferProxyTest {

    private static final String DECISION = "{\"outcome\":\"APPROVED\",\"salesRep\":\"Sam\",\"reason\":\"Fits the customer\"}";

    @Test
    void forwardsTheStatusOfTheOfferList() {
        String body = given().when().get("/api/crm/offers?status=PROPOSED").then().statusCode(200).extract().asString();

        assertThat(body).isEqualTo(OfferStubUpstreams.OFFERS);
        assertThat(OfferStubUpstreams.RECEIVED).contains("GET /offers?status=PROPOSED ");
    }

    @Test
    void forwardsTheDecisionAndReturnsTheAnswer() {
        String body = given().contentType("application/json").body(DECISION).when()
                .post("/api/crm/offers/" + OfferStubUpstreams.OFFER_ID + "/decision")
                .then().statusCode(200).extract().asString();

        assertThat(body).isEqualTo(OfferStubUpstreams.DECIDED);
        assertThat(OfferStubUpstreams.RECEIVED)
                .contains("POST /offers/" + OfferStubUpstreams.OFFER_ID + "/decision " + DECISION);
    }

    @Test
    void answersConflictWithTheSameBody() {
        String body = given().contentType("application/json").body(DECISION).when()
                .post("/api/crm/offers/" + OfferStubUpstreams.DECIDED_OFFER_ID + "/decision")
                .then().statusCode(409).extract().asString();

        assertThat(body).isEqualTo(OfferStubUpstreams.CONFLICT);
    }
}
