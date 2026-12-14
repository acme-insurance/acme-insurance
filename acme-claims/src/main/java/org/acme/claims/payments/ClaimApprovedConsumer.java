package org.acme.claims.payments;

import io.smallrye.common.annotation.RunOnVirtualThread;
import io.smallrye.reactive.messaging.kafka.api.IncomingKafkaRecordMetadata;
import jakarta.enterprise.context.ApplicationScoped;
import org.acme.api.claims.ClaimApproved;
import org.apache.kafka.common.header.Header;
import org.eclipse.microprofile.reactive.messaging.Acknowledgment;
import org.eclipse.microprofile.reactive.messaging.Incoming;
import org.eclipse.microprofile.reactive.messaging.Message;
import org.jboss.logging.Logger;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletionStage;

/**
 * Pays the claims of the {@code claim-approved} topic. A message is acknowledged once the payment is recorded (paid or rejected by the bank)
 * or
 * recognized as a duplicate. A message that cannot be read or paid goes to the dead-letter topic of its channel (see
 * {@code application.properties}).
 */
@ApplicationScoped
public class ClaimApprovedConsumer {

    private static final Logger LOG = Logger.getLogger(ClaimApprovedConsumer.class);
    private static final String OUTBOX_ID_HEADER = "outbox-id";

    private final PaymentService payments;

    public ClaimApprovedConsumer(PaymentService payments) {
        this.payments = payments;
    }

    /**
     * Pays an approved claim.
     *
     * @param message the {@code ClaimApproved} message
     * @return a stage completed once the message is acknowledged or rejected
     */
    @Incoming("claim-approved-payments")
    @Acknowledgment(Acknowledgment.Strategy.MANUAL)
    @RunOnVirtualThread
    public CompletionStage<Void> onApproved(Message<ClaimApproved> message) {
        ClaimApproved event = message.getPayload();
        if (event == null) {
            LOG.error("Unreadable claim approval, sent to the dead-letter topic");
            return message.nack(new IllegalArgumentException("Unreadable claim approval"));
        }
        try {
            String outboxId = outboxId(message);
            if (!payments.pay(outboxId, event.claimId(), event.policyNumber(), event.amount(), event.currency())) {
                LOG.debugf("Duplicate payment request ignored, outbox-id=%s", outboxId);
            }
        } catch (RuntimeException e) {
            try {
                if (!payments.paymentsOf(event.claimId()).isEmpty()) {
                    // A concurrent delivery of the same message won the race on the unique constraint.
                    return message.ack();
                }
            } catch (RuntimeException lookupFailure) {
                e.addSuppressed(lookupFailure);
            }
            LOG.errorf(e, "Cannot pay claim %s", event.claimId());
            return message.nack(e);
        }
        return message.ack();
    }

    private static String outboxId(Message<?> message) {
        Header header = message.getMetadata(IncomingKafkaRecordMetadata.class)
                .map(metadata -> metadata.getHeaders().lastHeader(OUTBOX_ID_HEADER)).orElse(null);
        if (header == null) {
            throw new IllegalArgumentException("Missing " + OUTBOX_ID_HEADER + " header");
        }
        return new String(header.value(), StandardCharsets.UTF_8);
    }
}
