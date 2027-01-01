package org.acme.identity;

import static io.restassured.RestAssured.given;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.specification.RequestSpecification;

@QuarkusTest
@TestProfile(SecurityOnProfile.class)
class SharedEndpointRolesTest {

    private static final String USAGE = "/usage/tokens?from=2040-01-01T00:00:00Z&to=2040-01-02T00:00:00Z";
    private static final String CALLS = "/audit/agent-calls?actor=x&from=2040-01-01T00:00:00Z&to=2040-01-02T00:00:00Z";

    @Test
    void ac1AnOperatorReadsTheUsageAndTheAgentCalls() {
        given(user("operator")).get(USAGE).then().statusCode(200);
        given(user("operator")).get(CALLS).then().statusCode(200);
    }

    @Test
    void ac3OtherRolesGet403() {
        for (String user : new String[] { "marie", "dupont", "regulator" }) {
            given(user(user)).get(USAGE).then().statusCode(403);
            given(user(user)).get(CALLS).then().statusCode(403);
        }
    }

    @Test
    void ac4WithoutCredentialsBothEndpointsAnswer401() {
        given().get(USAGE).then().statusCode(401);
        given().get(CALLS).then().statusCode(401);
    }

    private static RequestSpecification user(String name) {
        return given().auth().preemptive().basic(name, "demo");
    }
}
