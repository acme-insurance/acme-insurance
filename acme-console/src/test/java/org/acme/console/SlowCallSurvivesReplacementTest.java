package org.acme.console;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.Response;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

@QuarkusTest
@WithTestResource(SlowCallStub.class)
class SlowCallSurvivesReplacementTest {

    private static final ExecutorService CALLERS = Executors.newCachedThreadPool();

    @AfterAll
    static void stopCallers() {
        SlowCallStub.releaseSlowCall();
        CALLERS.shutdownNow();
    }

    @Test
    void aSlowCallStillGetsItsAnswerWhenAnotherCallReplacesTheClient() throws Exception {
        CompletableFuture<Response> slow = CompletableFuture.supplyAsync(
                () -> given().when().get("/api/crm/slow"), CALLERS);
        SlowCallStub.awaitSlowCall();

        given().when().get("/api/crm/customers/1").then().statusCode(502);
        SlowCallStub.releaseSlowCall();

        Response answer = slow.get();
        assertThat(answer.statusCode()).isEqualTo(200);
        assertThat(answer.asString()).endsWith(SlowCallStub.BODY);
    }
}
