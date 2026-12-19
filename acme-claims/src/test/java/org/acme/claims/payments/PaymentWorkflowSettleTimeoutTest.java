package org.acme.claims.payments;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.claims.KafkaTopic;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * The payment workflow does not wait for ever for an instance that never settles.
 */
@QuarkusTest
@TestProfile(SwitchablePaymentProfile.class)
class PaymentWorkflowSettleTimeoutTest {

    private static final String DEAD_LETTER_TOPIC = "claim-approved-payments-dlq";

    @Inject
    ClaimPaymentWorkflow workflow;

    @BeforeEach
    void switchPayments() {
        SwitchablePaymentService.mode = SwitchablePaymentService.Mode.HOLD;
        SwitchablePaymentService.recordPayment = true;
    }

    @Test
    void ac1AndAc3AnInstanceThatNeverSettlesTimesOutGoesToTheDeadLetterTopicAndLeavesNoRun()
            throws InterruptedException {
        UUID claimId = UUID.randomUUID();

        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), UUID.randomUUID().toString());
        assertThat(SwitchablePaymentService.entered.await(30, TimeUnit.SECONDS)).isTrue();
        assertThat(workflow.isRunning(claimId)).isTrue();

        try {
            await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(
                    KafkaTopic.recordsWithKey(DEAD_LETTER_TOPIC, claimId.toString())).hasSize(1));
            assertThat(workflow.isRunning(claimId)).isFalse();
        } finally {
            SwitchablePaymentService.release.countDown();
        }
    }
}
