package org.acme.console;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

@QuarkusTest
@WithTestResource(StubUpstreams.class)
class ClaimsProxyTest {

    @Test
    void returnsTheBodyOfTheApplicationUnchanged() {
        String body = given().when().get("/api/claims/claims/42?page=1").then().statusCode(200).extract().asString();

        assertThat(body).isEqualTo("{\"app\":\"claims\",\"path\":\"/claims/42\",\"query\":\"page=1\"}");
    }

    @Test
    void returnsTheStatusOfTheApplicationUnchanged() {
        String body = given().when().get("/api/claims/claims/42/missing").then().statusCode(404).extract().asString();

        assertThat(body).isEqualTo("{\"error\":\"not here\"}");
    }

    @Test
    void forwardsTheAdjusterQueueAtTheRootOfClaims() {
        String body = given().when().get("/api/claims/adjuster/claims?page=0").then().statusCode(200).extract().asString();

        assertThat(body).isEqualTo("{\"app\":\"claims\",\"path\":\"/adjuster/claims\",\"query\":\"page=0\"}");
    }
}
