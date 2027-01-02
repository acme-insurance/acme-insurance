package org.acme.claims.payments;

import io.smallrye.common.annotation.RunOnVirtualThread;
import io.smallrye.reactive.messaging.kafka.api.IncomingKafkaRecordMetadata;
import jakarta.enterprise.context.ApplicationScoped;
import org.acme.api.claims.ClaimApproved;
import org.acme.claims.messaging.ConsumerRetry;
import org.apache.kafka.common.header.Header;
import org.eclipse.microprofile.reactive.messaging.Acknowledgment;
import org.eclipse.microprofile.reactive.messaging.Incoming;
import org.jboss.logging.Logger;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Pays the claims of the {@code claim-approved} topic. A message is acknowledged when the method returns, once the
 * payment is recorded (paid or rejected by the bank) or recognized as a duplicate. When the payment is stored but the
 * workflow failed, the workflow runs once more before the message is acknowledged; when that run fails too, the
 * message is nacked. A database error is tried again (see {@link ConsumerRetry}). A message that cannot be read, has
 * no {@code outbox-id}, or cannot be paid makes the method throw: it is nacked and goes to the dead-letter topic of
 * its channel (see {@code application.properties}).
 */
@ApplicationScoped
public class ClaimApprovedConsumer {

    private static final Logger LOG = Logger.getLogger(ClaimApprovedConsumer.class);
    private static final String OUTBOX_ID_HEADER = "outbox-id";
    private static final String ON_BEHALF_OF_HEADER = "acme-on-behalf-of";

    private final PaymentService payments;
    private final ClaimPaymentWorkflow workflow;
    private final ConsumerRetry retry;

    public ClaimApprovedConsumer(PaymentService payments, ClaimPaymentWorkflow workflow, ConsumerRetry retry) {
        this.payments = payments;
        this.workflow = workflow;
        this.retry = retry;
    }

    /**
     * Pays an approved claim.
     *
     * @param event the {@code ClaimApproved} payload, {@code null} when the value could not be read
     * @param kafka the Kafka metadata of the record, which holds the {@code outbox-id} header
     */
    @Incoming("claim-approved-payments")
    @Acknowledgment(Acknowledgment.Strategy.POST_PROCESSING)
    @RunOnVirtualThread
    public void onApproved(ClaimApproved event, IncomingKafkaRecordMetadata<?, ?> kafka) {
        if (event == null) {
            LOG.error("Unreadable claim approval, sent to the dead-letter topic");
            throw new IllegalArgumentException("Unreadable claim approval");
        }
        retry.run(() -> pay(event, kafka));
    }

    private void pay(ClaimApproved event, IncomingKafkaRecordMetadata<?, ?> kafka) {
        try {
            workflow.run(request(event, kafka));
        } catch (RuntimeException e) {
            try {
                if (!payments.paymentsOf(event.claimId()).isEmpty()) {
                    // A concurrent delivery won the race on the unique constraint, or the payment is stored and its
                    // answer was not recorded. Run the workflow again: the payment is not made twice, and recording
                    // does nothing when the claim is no longer APPROVED.
                    runAgain(event, kafka);
                    return;
                }
            } catch (RuntimeException lookupFailure) {
                e.addSuppressed(lookupFailure);
            }
            LOG.errorf(e, "Cannot pay claim %s", event.claimId());
            throw e;
        }
    }

    /**
     * Runs the workflow again for a claim whose payment is stored. A failure is logged and rethrown: the message is
     * nacked and goes to the dead-letter topic. A replay finds the stored payment, so it does not pay twice.
     */
    private void runAgain(ClaimApproved event, IncomingKafkaRecordMetadata<?, ?> kafka) {
        try {
            workflow.run(request(event, kafka));
        } catch (RuntimeException again) {
            LOG.errorf(again, "Cannot record the payment answer of claim %s", event.claimId());
            throw again;
        }
    }

    private static ClaimPaymentRequest request(ClaimApproved event, IncomingKafkaRecordMetadata<?, ?> kafka) {
        return new ClaimPaymentRequest(outboxId(kafka), event.claimId(), event.policyNumber(), event.amount(),
                event.currency(), null, header(kafka, ON_BEHALF_OF_HEADER).orElse(null));
    }

    private static String outboxId(IncomingKafkaRecordMetadata<?, ?> kafka) {
        return header(kafka, OUTBOX_ID_HEADER)
                .orElseThrow(() -> new IllegalArgumentException("Missing " + OUTBOX_ID_HEADER + " header"));
    }

    private static Optional<String> header(IncomingKafkaRecordMetadata<?, ?> kafka, String name) {
        Header header = kafka.getHeaders().lastHeader(name);
        return header == null || header.value() == null ? Optional.empty()
                : Optional.of(new String(header.value(), StandardCharsets.UTF_8));
    }
}
