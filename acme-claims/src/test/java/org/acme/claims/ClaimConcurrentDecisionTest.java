package org.acme.claims;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.quarkus.virtual.threads.VirtualThreads;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

import static io.restassured.RestAssured.given;
import static org.awaitility.Awaitility.await;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class ClaimConcurrentDecisionTest {

    private static final int ATTEMPTS = 2;

    @Inject
    @VirtualThreads
    ExecutorService executor;

    @BeforeEach
    @AfterEach
    void clean() {
        // An approved claim is paid in the background: retry when its status changes during the delete.
        await().atMost(Duration.ofSeconds(30)).ignoreExceptions().untilAsserted(() ->
                QuarkusTransaction.requiringNew().run(() ->
                        ClaimEntity.<ClaimEntity>listAll().forEach(ClaimEntity::delete)));
    }

    private static UUID awaitingClaim() {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-2024-0042";
            claim.registeredAt = Instant.parse("2026-11-21T10:00:00Z");
            claim.incidentDate = LocalDate.parse("2026-11-20");
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damaged the roof";
            claim.status = ClaimStatus.AWAITING_ADJUSTER;
            claim.proposalJson = Proposals.generous();
            claim.persist();
            return claim.id;
        });
    }

    private static Map<String, Object> approval(int n) {
        return Map.of("outcome", "APPROVED", "amount", n + "00.00", "adjuster", "adjuster-" + n,
                "rationale", "Rationale " + n);
    }

    private static int post(UUID id, Map<String, Object> body) {
        return given().contentType(ContentType.JSON).body(body).when().post("/claims/{id}/decision", id)
                .then().extract().statusCode();
    }

    /**
     * Sends the approvals together; returns the status code of each, in request order.
     */
    private List<Integer> postTogether(UUID id) throws Exception {
        CountDownLatch ready = new CountDownLatch(ATTEMPTS);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();
        for (int i = 1; i <= ATTEMPTS; i++) {
            Map<String, Object> body = approval(i);
            futures.add(executor.submit(() -> {
                ready.countDown();
                go.await();
                return post(id, body);
            }));
        }
        ready.await();
        go.countDown();
        List<Integer> codes = new ArrayList<>();
        for (Future<Integer> future : futures) {
            try {
                codes.add(future.get());
            } catch (ExecutionException e) {
                throw new AssertionError(e.getCause());
            }
        }
        return codes;
    }

    @Test
    void ac1OneOfTwoConcurrentApprovalsGets200AndTheOtherGets409() throws Exception {
        UUID id = awaitingClaim();

        List<Integer> codes = postTogether(id);

        assertThat(codes).containsExactlyInAnyOrder(200, 409);
    }

    @Test
    void ac2TheStoredDecisionIsTheOneFromTheRequestThatGot200() throws Exception {
        UUID id = awaitingClaim();

        List<Integer> codes = postTogether(id);

        int winner = codes.indexOf(200) + 1;
        assertThat(winner).isPositive();
        ClaimResponse stored = given().when().get("/claims/{id}", id).then().statusCode(200).extract()
                .as(ClaimResponse.class);
        assertThat(stored.status()).isEqualTo(ClaimStatus.APPROVED);
        assertThat(stored.decision().amount()).isEqualByComparingTo(winner + "00.00");
        assertThat(stored.decision().adjuster()).isEqualTo("adjuster-" + winner);
        assertThat(stored.decision().rationale()).isEqualTo("Rationale " + winner);
    }
}
