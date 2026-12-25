package org.acme.console;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;

@QuarkusTest
@WithTestResource(StubUpstreams.class)
@TestProfile(UpstreamDownTest.ShortTimeout.class)
class UpstreamDownTest {

    /**
     * Pricing points at a port nobody listens on, and the timeout is one second.
     */
    public static class ShortTimeout implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("acme.console.pricing-url", "http://localhost:1", "acme.console.timeout", "1S");
        }
    }

    @Test
    void answers502NamingTheApplicationWhenItIsDown() {
        String application = given().when().get("/api/pricing/exposures/north").then()
                .statusCode(502)
                .contentType("application/json")
                .extract().jsonPath().getString("application");

        assertThat(application).isEqualTo("pricing");
    }

    @Test
    void forwardsToAnotherApplicationWhileOneIsDown() {
        given().when().get("/api/crm/customers/1").then().statusCode(200);
    }

    @Test
    void answers502WithinTheTimeoutWhenTheApplicationIsSlow() {
        long start = System.nanoTime();

        String application = given().when().get("/api/claims/slow").then().statusCode(502).extract().jsonPath().getString("application");

        assertThat(application).isEqualTo("claims");
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(4));
    }

    @Test
    void isReadyWhileAnUpstreamApplicationIsDown() {
        given().when().get("/q/health/ready").then().statusCode(200);
    }
}
