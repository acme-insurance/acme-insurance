package org.acme.identity;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@TestProfile(SecurityOnProfile.class)
class SecurityOnTest {

    @Inject
    CurrentActor actor;

    @Test
    void runForGivesThePersonInsideTheTaskOnly() {
        assertThat(actor.person()).isEmpty();

        String inside = actor.runFor("marie", () -> actor.person().orElse(""));

        assertThat(inside).isEqualTo("marie");
        assertThat(actor.person()).isEmpty();
    }

    @Test
    void runForWithoutPersonLeavesThePersonAsItIs() {
        String inside = actor.runFor(null, () -> actor.person().orElse("none"));

        assertThat(inside).isEqualTo("none");
    }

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
        assertThat(body.getString("workload")).isEqualTo("acme-identity");
    }

    /**
     * A Kafka consumer runs without a request: there is no person, and no failure.
     */
    @Test
    void outsideARequestThereIsNoPerson() {
        CompletableFuture<Optional<String>> person = new CompletableFuture<>();
        Thread.ofVirtual().start(() -> {
            try {
                person.complete(actor.person());
            } catch (RuntimeException e) {
                person.completeExceptionally(e);
            }
        });
        assertThat(person.join()).isEmpty();
    }
}
