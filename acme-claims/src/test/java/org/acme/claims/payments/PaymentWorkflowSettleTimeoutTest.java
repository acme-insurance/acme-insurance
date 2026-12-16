package org.acme.claims.payments;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.claims.KafkaTopic;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * The payment workflow does not wait for ever for an instance that never settles.
 */
@QuarkusTest
@TestProfile(SettleTimeoutProfile.class)
class PaymentWorkflowSettleTimeoutTest {

    private static final String DEAD_LETTER_TOPIC = "claim-approved-payments-dlq";

    @Inject
    ClaimPaymentWorkflow workflow;

    @Test
    void ac1AndAc3AnInstanceThatNeverSettlesTimesOutGoesToTheDeadLetterTopicAndLeavesNoRun()
            throws InterruptedException {
        HeldPaymentService.release = new CountDownLatch(1);
        HeldPaymentService.entered = new CountDownLatch(1);
        UUID claimId = UUID.randomUUID();

        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), UUID.randomUUID().toString());
        assertThat(HeldPaymentService.entered.await(30, TimeUnit.SECONDS)).isTrue();
        assertThat(workflow.isRunning(claimId)).isTrue();

        try {
            await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(
                    KafkaTopic.recordsWithKey(DEAD_LETTER_TOPIC, claimId.toString())).hasSize(1));
            assertThat(workflow.isRunning(claimId)).isFalse();
        } finally {
            HeldPaymentService.release.countDown();
        }
    }
}
