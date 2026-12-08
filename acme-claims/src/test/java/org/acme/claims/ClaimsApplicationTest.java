package org.acme.claims;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;

@QuarkusTest
class ClaimsApplicationTest {

    @Test
    void applicationStartsAndReportsReady() {
        given().when().get("/q/health/ready").then().statusCode(200);
    }
}
