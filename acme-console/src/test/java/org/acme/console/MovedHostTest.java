package org.acme.console;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@QuarkusTest
@WithTestResource(MovingHostStub.class)
class MovedHostTest {

    @BeforeEach
    void resetStub() {
        MovingHostStub.reset();
    }

    @Test
    void forwardsToTheNewAddressWhileTheCallsContinue() {
        given().when().get("/api/crm/customers/1").then().statusCode(200);

        MovingHostStub.moveToNewAddress();

        await().atMost(Duration.ofSeconds(10)).pollInterval(Duration.ofMillis(200))
                .until(() -> given().when().get("/api/crm/customers/1").statusCode() == 200);
    }

    @Test
    void answers502NamingTheApplicationWhenItDoesNotAnswer() {
        MovingHostStub.silenceBoth();

        String application = given().when().get("/api/crm/customers/1").then().statusCode(502)
                .extract().jsonPath().getString("application");

        assertThat(application).isEqualTo("crm");
    }

    @Test
    void sendsAPostOnlyOnceWhenTheApplicationDoesNotAnswer() {
        MovingHostStub.silenceBoth();

        given().contentType("application/json").body("{}").when().post("/api/crm/customers").then().statusCode(502);

        assertThat(MovingHostStub.requests()).isEqualTo(1);
    }
}
