package org.acme.identity;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@TestProfile(SecurityOnProfile.class)
class SecurityOnTest {

    @Test
    void ac2AnonymousGets401MarieGets403DupontGets200() {
        given().get("/test/actor").then().statusCode(401);
        given().auth().preemptive().basic("marie", "demo").get("/test/actor").then().statusCode(403);
        given().auth().preemptive().basic("dupont", "demo").get("/test/actor").then().statusCode(200);
    }

    @Test
    void ac3ThePersonIsTheUserAndTheWorkloadIsTheApplicationName() {
        var body = given().auth().preemptive().basic("dupont", "demo").get("/test/actor")
                .then().statusCode(200).extract().jsonPath();
        assertThat(body.getString("person")).isEqualTo("dupont");
        assertThat(body.getString("workload")).isEqualTo("acme-middleware");
    }
}
