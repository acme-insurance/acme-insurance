package org.acme.console;

import static io.restassured.RestAssured.given;
import static org.acme.console.RippleStubUpstreams.CLAIM_ID;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

/**
 * The three columns of the ripple screen read through the console. The browser calls the console, which forwards.
 */
@QuarkusTest
@WithTestResource(RippleStubUpstreams.class)
class RippleProxyTest {

    @Test
    void forwardsTheExposureCallWithItsPathAndQueryAndReturnsItsAnswer() {
        String body = given().when().get("/api/pricing/exposures/FR-69?incidentType=HAIL")
                .then().statusCode(200).extract().asString();

        assertThat(body).isEqualTo(RippleStubUpstreams.EXPOSURE);
        assertThat(RippleStubUpstreams.RECEIVED).contains("/exposures/FR-69?incidentType=HAIL");
    }

    @Test
    void returnsThePaymentTheLossAndTheInteractionOfAClaimUnchanged() {
        String payments = given().when().get("/api/claims/claims/" + CLAIM_ID + "/payments")
                .then().statusCode(200).extract().asString();
        String losses = given().when().get("/api/pricing/claims/" + CLAIM_ID + "/losses")
                .then().statusCode(200).extract().asString();
        String interactions = given().when().get("/api/crm/claims/" + CLAIM_ID + "/interactions")
                .then().statusCode(200).extract().asString();

        assertThat(payments).isEqualTo(RippleStubUpstreams.PAYMENT);
        assertThat(losses).isEqualTo(RippleStubUpstreams.LOSS);
        assertThat(interactions).isEqualTo(RippleStubUpstreams.INTERACTION);
    }
}
