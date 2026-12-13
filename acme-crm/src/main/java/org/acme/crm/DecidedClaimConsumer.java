package org.acme.crm;

import io.smallrye.common.annotation.RunOnVirtualThread;
import io.smallrye.reactive.messaging.kafka.api.IncomingKafkaRecordMetadata;
import jakarta.enterprise.context.ApplicationScoped;
import org.acme.api.claims.ClaimApproved;
import org.acme.api.claims.ClaimRejected;
import org.apache.kafka.common.header.Header;
import org.eclipse.microprofile.reactive.messaging.Acknowledgment;
import org.eclipse.microprofile.reactive.messaging.Incoming;
import org.eclipse.microprofile.reactive.messaging.Message;
import org.jboss.logging.Logger;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/**
 * Consumes the claim decisions of the Claims application. Messages are acknowledged after the interaction is stored.
 * A message that cannot be read or stored goes to the dead-letter topic of its channel (see
 * {@code application.properties}).
 */
@ApplicationScoped
public class DecidedClaimConsumer {

    private static final Logger LOG = Logger.getLogger(DecidedClaimConsumer.class);
    private static final String OUTBOX_ID_HEADER = "outbox-id";

    private final DecidedClaimRecorder recorder;

    DecidedClaimConsumer(DecidedClaimRecorder recorder) {
        this.recorder = recorder;
    }

    /**
     * Records an approved claim.
     *
     * @param message the {@code ClaimApproved} message
     * @return a stage completed once the message is acknowledged
     */
    @Incoming("claim-approved")
    @Acknowledgment(Acknowledgment.Strategy.MANUAL)
    @RunOnVirtualThread
    public CompletionStage<Void> onApproved(Message<ClaimApproved> message) {
        ClaimApproved event = message.getPayload();
        if (event == null) {
            return rejectUnreadable(message);
        }
        return store(message, event.customerId(), event.claimId(), event.policyNumber(),
                InteractionOutcome.APPROVED, event.approvedAt());
    }

    /**
     * Records a rejected claim.
     *
     * @param message the {@code ClaimRejected} message
     * @return a stage completed once the message is acknowledged
     */
    @Incoming("claim-rejected")
    @Acknowledgment(Acknowledgment.Strategy.MANUAL)
    @RunOnVirtualThread
    public CompletionStage<Void> onRejected(Message<ClaimRejected> message) {
        ClaimRejected event = message.getPayload();
        if (event == null) {
            return rejectUnreadable(message);
        }
        return store(message, event.customerId(), event.claimId(), event.policyNumber(),
                InteractionOutcome.REJECTED, event.rejectedAt());
    }

    private CompletionStage<Void> store(Message<?> message, String customerId, java.util.UUID claimId,
            String policyNumber, InteractionOutcome outcome, java.time.Instant decidedAt) {
        String outboxId;
        try {
            outboxId = outboxId(message);
        } catch (IllegalArgumentException e) {
            LOG.errorf("Claim decision of claim %s without %s header, sent to the dead-letter topic", claimId,
                    OUTBOX_ID_HEADER);
            return message.nack(e);
        }
        try {
            boolean stored = recorder.record(outboxId, customerId, claimId, policyNumber, outcome, decidedAt);
            if (!stored) {
                LOG.debugf("Duplicate message ignored, outbox-id=%s", outboxId);
            }
        } catch (RuntimeException e) {
            if (recorder.isStored(outboxId)) {
                // A concurrent delivery of the same message won the race on the unique constraint.
                return message.ack();
            }
            LOG.errorf(e, "Cannot store the interaction of claim %s", claimId);
            return message.nack(e);
        }
        return message.ack();
    }

    private CompletionStage<Void> rejectUnreadable(Message<?> message) {
        LOG.error("Unreadable claim decision, sent to the dead-letter topic");
        return message.nack(new IllegalArgumentException("Unreadable claim decision"));
    }

    private static String outboxId(Message<?> message) {
        Header header = message.getMetadata(IncomingKafkaRecordMetadata.class)
                .map(metadata -> metadata.getHeaders().lastHeader(OUTBOX_ID_HEADER)).orElse(null);
        if (header == null) {
            throw new IllegalArgumentException("Missing " + OUTBOX_ID_HEADER + " header");
        }
        return new String(header.value(), java.nio.charset.StandardCharsets.UTF_8);
    }
}
