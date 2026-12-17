package org.acme.claims.payments;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The steps of a timed-out payment workflow instance are cancelled, whatever thread runs them.
 */
@QuarkusTest
@TestProfile(StuckPaymentProfile.class)
class ClaimPaymentWorkflowOtherThreadTest {

    @Inject
    ClaimPaymentWorkflow workflow;

    @BeforeEach
    void reset() {
        StuckPaymentService.reset();
    }

    private static ClaimPaymentRequest request(UUID claimId) {
        return new ClaimPaymentRequest(UUID.randomUUID().toString(), claimId, "CAR-2024-0042",
                new BigDecimal("4800.00"), "EUR");
    }

    private static <T> T onAnotherThread(Callable<T> task) throws Exception {
        try (ExecutorService other = Executors.newSingleThreadExecutor()) {
            return other.submit(task).get(10, TimeUnit.SECONDS);
        }
    }

    private void timeOut(ClaimPaymentRequest request) throws InterruptedException {
        StuckPaymentService.ignoreInterrupt = true;
        assertThatThrownBy(() -> workflow.run(request)).isInstanceOf(IllegalStateException.class);
        assertThat(StuckPaymentService.interrupted.await(10, TimeUnit.SECONDS)).isTrue();
    }

    private ClaimPaymentRequest cancelledRunOf(ClaimPaymentRequest request) {
        return request.withRunId(workflow.cancelledRunIds(request.claimId()).iterator().next());
    }

    @Test
    void ac1RecordAnswerOnAnotherThreadThrowsAfterTheTimeout() throws Exception {
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();
        ClaimPaymentRequest request = request(claimId);
        timeOut(request);

        assertThatThrownBy(() -> onAnotherThread(() -> workflow.recordAnswer(cancelledRunOf(request))))
                .isInstanceOf(ExecutionException.class).hasCauseInstanceOf(CancellationException.class);

        assertThat(StuckPaymentService.lookups).hasValue(0);
        assertThat(ClaimPaymentWorkflowTest.statusOf(claimId)).isEqualTo(ClaimStatus.APPROVED);
    }

    @Test
    void ac2MarkWaitingOnAnotherThreadThrowsAfterTheTimeout() throws Exception {
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();
        ClaimPaymentRequest request = request(claimId);
        timeOut(request);

        assertThatThrownBy(
                () -> onAnotherThread(() -> workflow.markWaiting(new ClaimPaymentWorkflow.PaymentAnswer(cancelledRunOf(request), true))))
                .isInstanceOf(ExecutionException.class).hasCauseInstanceOf(CancellationException.class);

        assertThat(workflow.waitingInstance(claimId)).isEmpty();
    }

    @Test
    void ac3StepsOnAnotherThreadRunAsBeforeWhenTheInstanceSettles() throws Exception {
        StuckPaymentService.recordPayment = true;
        StuckPaymentService.release.countDown();
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();
        ClaimPaymentRequest request = request(claimId);
        workflow.run(request);

        ClaimPaymentWorkflow.PaymentAnswer answer = onAnotherThread(() -> workflow.recordAnswer(request));
        ClaimPaymentWorkflow.PaymentAnswer marked = onAnotherThread(() -> workflow.markWaiting(answer));

        assertThat(answer.rejected()).isFalse();
        assertThat(marked).isEqualTo(answer);
    }

    @Test
    void aRetryAfterATimeoutIsNotCancelledByTheOldInstance() throws Exception {
        StuckPaymentService.recordPayment = true;
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();
        ClaimPaymentRequest request = request(claimId);
        timeOut(request);
        ClaimPaymentRequest retry = request.withRunId(UUID.randomUUID());

        ClaimPaymentWorkflow.PaymentAnswer answer = onAnotherThread(() -> workflow.recordAnswer(retry));
        ClaimPaymentWorkflow.PaymentAnswer marked = onAnotherThread(() -> workflow.markWaiting(answer));

        assertThat(workflow.cancelledRunIds(claimId)).hasSize(1);
        assertThat(marked).isEqualTo(answer);
    }

    @Test
    void aSecondTimeoutKeepsTheFirstInstanceCancelled() throws Exception {
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();
        ClaimPaymentRequest request = request(claimId);
        timeOut(request);
        ClaimPaymentRequest first = cancelledRunOf(request);
        timeOut(request);

        assertThat(workflow.cancelledRunIds(claimId)).hasSize(2).contains(first.runId());
        assertThatThrownBy(() -> onAnotherThread(() -> workflow.recordAnswer(first)))
                .isInstanceOf(ExecutionException.class).hasCauseInstanceOf(CancellationException.class);
    }
}
