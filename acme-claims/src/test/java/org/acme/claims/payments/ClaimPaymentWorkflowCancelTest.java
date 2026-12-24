package org.acme.claims.payments;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import io.quarkus.virtual.threads.VirtualThreads;
import java.util.concurrent.ExecutorService;
import org.acme.api.claims.ClaimStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

/**
 * A payment workflow instance that times out is cancelled.
 */
@QuarkusTest
@TestProfile(SwitchablePaymentProfile.class)
class ClaimPaymentWorkflowCancelTest {

    @Inject
    ClaimPaymentWorkflow workflow;

    @Inject
    @VirtualThreads
    ExecutorService executor;

    private final CountDownLatch releaseFirst = new CountDownLatch(1);

    @BeforeEach
    void holdPayments() {
        SwitchablePaymentService.mode = SwitchablePaymentService.Mode.HOLD;
    }

    private static ClaimPaymentRequest request(UUID claimId) {
        return new ClaimPaymentRequest(UUID.randomUUID().toString(), claimId, "CAR-2024-0042",
                new BigDecimal("4800.00"), "EUR");
    }

    @Test
    void ac1TheThreadOfATimedOutInstanceIsInterrupted() throws InterruptedException {
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();

        assertThatThrownBy(() -> workflow.run(request(claimId))).isInstanceOf(IllegalStateException.class);

        assertThat(SwitchablePaymentService.interrupted.await(10, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void ac2AStepThatReturnsAfterTheTimeoutIsTheLastOne() throws InterruptedException {
        SwitchablePaymentService.ignoreInterrupt = true;
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();

        assertThatThrownBy(() -> workflow.run(request(claimId))).isInstanceOf(IllegalStateException.class);
        assertThat(SwitchablePaymentService.interrupted.await(10, TimeUnit.SECONDS)).isTrue();
        SwitchablePaymentService.release.countDown();

        // The JPA provider runs the steps on a pooled thread that stays alive: wait for the step to return and the
        // instance to end instead.
        assertThat(SwitchablePaymentService.returned.await(10, TimeUnit.SECONDS)).isTrue();
        await().atMost(Duration.ofSeconds(10)).until(() -> workflow.cancelledRunIds(claimId).isEmpty());
        assertThat(SwitchablePaymentService.lookups).hasValue(0);
        assertThat(ClaimPaymentWorkflowTest.statusOf(claimId)).isEqualTo(ClaimStatus.APPROVED);
        assertThat(workflow.isRunning(claimId)).isFalse();
    }

    @Test
    void ac3AnInstanceThatSettlesIsNotInterrupted() {
        SwitchablePaymentService.recordPayment = true;
        SwitchablePaymentService.release.countDown();
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();

        workflow.run(request(claimId));

        assertThat(ClaimPaymentWorkflowTest.statusOf(claimId)).isEqualTo(ClaimStatus.PAID);
        assertThat(SwitchablePaymentService.thread.isInterrupted()).isFalse();
        assertThat(SwitchablePaymentService.interrupted.getCount()).isEqualTo(1);
    }

    @AfterEach
    void releaseAll() {
        releaseFirst.countDown();
    }

    private UUID timeOut(UUID claimId) {
        Set<UUID> before = new HashSet<>(workflow.cancelledRunIds(claimId));
        assertThatThrownBy(() -> workflow.run(request(claimId))).isInstanceOf(IllegalStateException.class);
        Set<UUID> added = new HashSet<>(workflow.cancelledRunIds(claimId));
        added.removeAll(before);
        assertThat(added).hasSize(1);
        return added.iterator().next();
    }

    private void assertStepsCancelled(UUID claimId, UUID runId) {
        ClaimPaymentRequest request = request(claimId).withRunId(runId);
        assertThatThrownBy(() -> workflow.recordAnswer(request)).isInstanceOf(CancellationException.class);
        assertThatThrownBy(() -> workflow.markWaiting(new ClaimPaymentWorkflow.PaymentAnswer(request, true)))
                .isInstanceOf(CancellationException.class);
        assertThat(ClaimPaymentWorkflowTest.statusOf(claimId)).isEqualTo(ClaimStatus.APPROVED);
    }

    @Test
    void ac1ARetryThatTimesOutDoesNotUncancelTheFirstInstance() {
        SwitchablePaymentService.ignoreInterrupt = true;
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();

        UUID first = timeOut(claimId);
        UUID second = timeOut(claimId);

        assertThat(workflow.cancelledRunIds(claimId)).containsExactlyInAnyOrder(first, second);
        assertStepsCancelled(claimId, first);
        assertStepsCancelled(claimId, second);
    }

    @Test
    void ac2WhenTheFirstInstanceEndsTheSecondStaysCancelled() {
        SwitchablePaymentService.ignoreInterrupt = true;
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();
        // Each held payment waits on the latch that was current when it started.
        CountDownLatch releaseSecond = SwitchablePaymentService.release;
        SwitchablePaymentService.release = releaseFirst;
        UUID first = timeOut(claimId);
        SwitchablePaymentService.release = releaseSecond;
        UUID second = timeOut(claimId);
        assertThat(workflow.cancelledRunIds(claimId)).containsExactlyInAnyOrder(first, second);

        releaseFirst.countDown();

        await().atMost(Duration.ofSeconds(10))
                .until(() -> workflow.cancelledRunIds(claimId).equals(Set.of(second)));
        assertThat(workflow.cancelledRunIds(claimId)).doesNotContain(first);
        assertStepsCancelled(claimId, second);
    }

    @Test
    void ac3ACancelAfterTheWorkflowEndedLeavesNoEntry() {
        SwitchablePaymentService.recordPayment = true;
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();
        executor.execute(() -> workflow.run(request(claimId)));
        await().atMost(Duration.ofSeconds(10)).until(() -> workflow.runOf(claimId).isPresent());
        ClaimPaymentWorkflow.Run run = workflow.runOf(claimId).orElseThrow();
        SwitchablePaymentService.release.countDown();
        await().atMost(Duration.ofSeconds(10)).until(() -> !workflow.isRunning(claimId));

        workflow.cancel(claimId, run);

        assertThat(workflow.cancelledRunIds(claimId)).isEmpty();
    }
}
