package org.acme.console;

import static io.restassured.RestAssured.given;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

@QuarkusTest
@WithTestResource(StaleConnectionStub.class)
class MovedUpstreamTest {

    @Test
    void forwardsAgainWhenTheOldAddressNoLongerAnswers() {
        given().when().get("/api/crm/customers/1").then().statusCode(200);

        StaleConnectionStub.moveAway();

        given().when().get("/api/crm/customers/1").then().statusCode(200);
        given().when().get("/api/crm/customers/1").then().statusCode(200);
    }
}
