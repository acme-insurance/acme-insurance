package org.acme.console;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

@QuarkusTest
@WithTestResource(StubUpstreams.class)
class PricingProxyTest {

    @Test
    void returnsTheBodyOfTheApplicationUnchanged() {
        String body = given().when().get("/api/pricing/exposures/north?page=1").then().statusCode(200).extract().asString();

        assertThat(body).isEqualTo("{\"app\":\"pricing\",\"path\":\"/exposures/north\",\"query\":\"page=1\"}");
    }

    @Test
    void returnsTheStatusOfTheApplicationUnchanged() {
        String body = given().when().get("/api/pricing/exposures/missing").then().statusCode(404).extract().asString();

        assertThat(body).isEqualTo("{\"error\":\"not here\"}");
    }
}
