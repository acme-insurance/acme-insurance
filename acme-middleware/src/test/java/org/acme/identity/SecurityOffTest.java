package org.acme.identity;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class SecurityOffTest {

    @Test
    void ac1AnEndpointForAdjustersIsOpenAndThereIsNoPerson() {
        var body = given().get("/test/actor").then().statusCode(200).extract().jsonPath();
        assertThat(body.getString("person")).isEmpty();
    }

    @Test
    void ac4ValidCredentialsGiveNoPersonWhenSecurityIsOff() {
        var body = given().auth().preemptive().basic("dupont", "demo").get("/test/actor")
                .then().statusCode(200).extract().jsonPath();
        assertThat(body.getString("person")).isEmpty();
    }
}
