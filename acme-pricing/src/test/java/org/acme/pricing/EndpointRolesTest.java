package org.acme.pricing;

import static io.restassured.RestAssured.given;

import java.util.UUID;

import org.acme.identity.SecurityOnProfile;
import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.specification.RequestSpecification;

@QuarkusTest
@TestProfile(SecurityOnProfile.class)
class EndpointRolesTest {

    private static final String LOSSES = "/claims/" + UUID.randomUUID() + "/losses";
    private static final String EXPOSURE = "/exposures/FR-13?incidentType=HAIL";
    private static final String RISK = "/policies/CAR-2024-0042/risk";

    @Test
    void ac1AnAdjusterReadsTheLossesTheExposureAndTheRisk() {
        given(user("dupont")).get(LOSSES).then().statusCode(200);
        given(user("dupont")).get(EXPOSURE).then().statusCode(200);
        given(user("dupont")).get(RISK).then().statusCode(404);
    }

    @Test
    void ac1ARegulatorReadsTheLossesTheExposureAndTheRisk() {
        given(user("regulator")).get(LOSSES).then().statusCode(200);
        given(user("regulator")).get(EXPOSURE).then().statusCode(200);
        given(user("regulator")).get(RISK).then().statusCode(404);
    }

    @Test
    void ac3ACustomerAndAnOperatorGet403() {
        for (String user : new String[] { "marie", "operator" }) {
            given(user(user)).get(LOSSES).then().statusCode(403);
            given(user(user)).get(EXPOSURE).then().statusCode(403);
            given(user(user)).get(RISK).then().statusCode(403);
        }
    }

    @Test
    void ac4WithoutCredentialsEveryEndpointAnswers401() {
        given().get(LOSSES).then().statusCode(401);
        given().get(EXPOSURE).then().statusCode(401);
        given().get(RISK).then().statusCode(401);
    }

    private static RequestSpecification user(String name) {
        return given().auth().preemptive().basic(name, "demo");
    }
}
