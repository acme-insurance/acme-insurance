package org.acme.console;

import static io.restassured.RestAssured.given;
import static org.acme.console.IbanStubUpstreams.CLAIM_ID;
import static org.acme.console.IbanStubUpstreams.PAID_CLAIM_ID;
import static org.acme.console.IbanStubUpstreams.REFUSED_CLAIM_ID;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

/**
 * The IBAN form posts the corrected IBAN through the console, which forwards it to Claims.
 */
@QuarkusTest
@WithTestResource(IbanStubUpstreams.class)
class IbanProxyTest {

    private static final String REQUEST = "{\"iban\":\"FR76 3000 6000 0112 3456 7890 189\"}";

    @Test
    void forwardsTheIbanUnchangedAndReturnsTheAnswerOfClaims() {
        String body = given().contentType("application/json").body(REQUEST)
                .when().post("/api/claims/claims/" + CLAIM_ID + "/payment/iban")
                .then().statusCode(202).extract().asString();

        assertThat(body).isEqualTo(IbanStubUpstreams.ACCEPTED);
        assertThat(IbanStubUpstreams.RECEIVED).contains("POST /claims/" + CLAIM_ID + "/payment/iban " + REQUEST);
    }

    @Test
    void answers400WithTheSameBodyWhenClaimsRefusesTheIban() {
        String body = given().contentType("application/json").body(REQUEST)
                .when().post("/api/claims/claims/" + REFUSED_CLAIM_ID + "/payment/iban")
                .then().statusCode(400).extract().asString();

        assertThat(body).isEqualTo(IbanStubUpstreams.NOT_VALID);
    }

    @Test
    void answers409WithTheSameBodyWhenThePaymentIsNotRejected() {
        String body = given().contentType("application/json").body(REQUEST)
                .when().post("/api/claims/claims/" + PAID_CLAIM_ID + "/payment/iban")
                .then().statusCode(409).extract().asString();

        assertThat(body).isEqualTo(IbanStubUpstreams.NOT_REJECTED);
    }
}
