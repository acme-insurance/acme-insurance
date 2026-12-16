package org.acme.claims.payments;

import cloud.openworkflow.sdk.impl.WorkflowInstance;
import io.quarkus.signals.Signal;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * The payment workflow of a claim that the bank rejects waits for a corrected IBAN, without holding the Kafka message.
 */
@QuarkusTest
@TestProfile(InvalidIbanProfile.class)
class ClaimPaymentWaitTest {

    private static final String CONSUMER_GROUP = "acme-claims-payments";

    @Inject
    ClaimPaymentWorkflow workflow;

    @Inject
    PaymentService payments;

    @Inject
    Signal<IbanCorrected> ibanCorrected;

    private UUID rejectedClaim() {
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();
        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), UUID.randomUUID().toString());
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(ClaimPaymentWorkflowTest.statusOf(claimId))
                .isEqualTo(ClaimStatus.PAYMENT_REJECTED));
        return claimId;
    }

    @Test
    void ac1ARejectedPaymentLeavesTheInstanceWaitingForACorrection() {
        UUID claimId = rejectedClaim();

        await().atMost(Duration.ofSeconds(10)).untilAsserted(
                () -> assertThat(workflow.waitingInstance(claimId)).isPresent());
        await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(workflow.waitingInstance(claimId)).isPresent();
            assertThat(ClaimPaymentWorkflowTest.statusOf(claimId)).isEqualTo(ClaimStatus.PAYMENT_REJECTED);
        });
    }

    @Test
    void ac2TheMessageIsAcknowledgedWhileTheInstanceWaits() {
        UUID claimId = rejectedClaim();
        await().atMost(Duration.ofSeconds(10)).untilAsserted(
                () -> assertThat(workflow.waitingInstance(claimId)).isPresent());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(unacknowledgedMessages()).isZero());
        assertThat(workflow.waitingInstance(claimId)).isPresent();
    }

    @Test
    void ac4ACorrectionEndsTheWaitingInstanceAndKeepsTheClaimRejected() {
        UUID claimId = rejectedClaim();
        await().atMost(Duration.ofSeconds(10)).untilAsserted(
                () -> assertThat(workflow.waitingInstance(claimId)).isPresent());
        UUID other = rejectedClaim();
        await().atMost(Duration.ofSeconds(10)).untilAsserted(
                () -> assertThat(workflow.waitingInstance(other)).isPresent());

        ibanCorrected.publish(new IbanCorrected(claimId, "DE89370400440532013000"));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(
                () -> assertThat(workflow.waitingInstance(claimId)).isEmpty());
        assertThat(ClaimPaymentWorkflowTest.statusOf(claimId)).isEqualTo(ClaimStatus.PAYMENT_REJECTED);
        assertThat(workflow.waitingInstance(other)).isPresent();
    }

    @Test
    void ac5ADuplicateMessageStartsNoSecondInstanceAndNoSecondPayment() {
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();
        String outboxId = UUID.randomUUID().toString();
        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), outboxId);
        await().atMost(Duration.ofSeconds(30)).untilAsserted(
                () -> assertThat(workflow.waitingInstance(claimId)).isPresent());
        WorkflowInstance first = workflow.waitingInstance(claimId).orElseThrow();

        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), outboxId);
        // A message sent after the duplicate is paid: the duplicate was consumed before it.
        UUID next = ClaimPaymentWorkflowTest.approvedClaim();
        ClaimApprovedMessages.publish(next, ClaimApprovedMessages.marie(next), UUID.randomUUID().toString());
        await().atMost(Duration.ofSeconds(30)).untilAsserted(
                () -> assertThat(workflow.waitingInstance(next)).isPresent());

        assertThat(workflow.waitingInstance(claimId)).containsSame(first);
        assertThat(payments.paymentsOf(claimId)).hasSize(1);
    }

    /**
     * Counts the messages of the {@code claim-approved} topic that the payments group did not commit yet.
     */
    private static long unacknowledgedMessages() throws Exception {
        String servers = ConfigProvider.getConfig().getValue("kafka.bootstrap.servers", String.class);
        try (AdminClient admin = AdminClient.create(Map.of(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, servers))) {
            Map<TopicPartition, OffsetAndMetadata> committed = admin.listConsumerGroupOffsets(CONSUMER_GROUP)
                    .partitionsToOffsetAndMetadata().get();
            var ends = admin.listOffsets(committed.keySet().stream().collect(java.util.stream.Collectors.toMap(
                    tp -> tp, tp -> org.apache.kafka.clients.admin.OffsetSpec.latest()))).all().get();
            return committed.entrySet().stream().filter(e -> ClaimApprovedMessages.TOPIC.equals(e.getKey().topic()))
                    .mapToLong(e -> ends.get(e.getKey()).offset() - e.getValue().offset()).sum();
        }
    }
}
