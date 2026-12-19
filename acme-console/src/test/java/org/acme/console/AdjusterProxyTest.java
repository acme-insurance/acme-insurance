package org.acme.console;

import static io.restassured.RestAssured.given;
import static org.acme.console.AdjusterStubUpstreams.CLAIM_ID;
import static org.acme.console.AdjusterStubUpstreams.REJECTED_CLAIM_ID;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

/**
 * The adjuster screens read the queue and post decisions through the console, which forwards them to Claims.
 */
@QuarkusTest
@WithTestResource(AdjusterStubUpstreams.class)
class AdjusterProxyTest {

    private static final String APPROVAL = "{\"outcome\":\"APPROVED\",\"amount\":4800.00,\"adjuster\":\"Jane Doe\","
            + "\"rationale\":\"Hail damage confirmed by the photos\"}";

    @Test
    void returnsTheAdjusterQueueUnchangedAndForwardsThePage() {
        String body = given().when().get("/api/claims/adjuster/claims?page=0")
                .then().statusCode(200).extract().asString();

        assertThat(body).isEqualTo(AdjusterStubUpstreams.QUEUE);
        assertThat(AdjusterStubUpstreams.RECEIVED).anyMatch(call -> call.startsWith("GET /adjuster/claims?page=0"));
    }

    @Test
    void forwardsTheDecisionUnchangedAndReturnsTheClaim() {
        String body = given().contentType("application/json").body(APPROVAL)
                .when().post("/api/claims/claims/" + CLAIM_ID + "/decision")
                .then().statusCode(200).extract().asString();

        assertThat(body).isEqualTo(AdjusterStubUpstreams.DECIDED);
        assertThat(AdjusterStubUpstreams.RECEIVED)
                .contains("POST /claims/" + CLAIM_ID + "/decision " + APPROVAL);
    }

    @Test
    void answers400WithTheSameBodyWhenClaimsRefusesTheDecision() {
        String body = given().contentType("application/json")
                .body("{\"outcome\":\"APPROVED\",\"amount\":4800.00,\"adjuster\":\"Jane Doe\",\"rationale\":\"\"}")
                .when().post("/api/claims/claims/" + REJECTED_CLAIM_ID + "/decision")
                .then().statusCode(400).extract().asString();

        assertThat(body).isEqualTo(AdjusterStubUpstreams.VALIDATION_ERROR);
    }
}
