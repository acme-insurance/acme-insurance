package org.acme.crm;

import io.smallrye.common.annotation.RunOnVirtualThread;
import io.smallrye.reactive.messaging.kafka.api.IncomingKafkaRecordMetadata;
import jakarta.enterprise.context.ApplicationScoped;
import org.acme.api.claims.ClaimApproved;
import org.acme.api.claims.ClaimRejected;
import org.eclipse.microprofile.reactive.messaging.Acknowledgment;
import org.eclipse.microprofile.reactive.messaging.Incoming;
import org.jboss.logging.Logger;

import java.util.Optional;

/**
 * Consumes the claim decisions of the Claims application. A message is acknowledged when the method returns, once the
 * interaction is stored. A message that cannot be read or stored makes the method throw: it is nacked and goes to the
 * dead-letter topic of its channel (see {@code application.properties}).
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
     * @param event the {@code ClaimApproved} payload, {@code null} when the value could not be read
     * @param kafka the Kafka metadata of the record, which holds the {@code outbox-id} header
     */
    @Incoming("claim-approved")
    @Acknowledgment(Acknowledgment.Strategy.POST_PROCESSING)
    @RunOnVirtualThread
    public void onApproved(ClaimApproved event, IncomingKafkaRecordMetadata<?, ?> kafka) {
        if (event == null) {
            throw unreadable();
        }
        store(kafka, event.customerId(), event.claimId(), event.policyNumber(), InteractionOutcome.APPROVED,
                event.approvedAt(), event.incidentType());
    }

    /**
     * Records a rejected claim.
     *
     * @param event the {@code ClaimRejected} payload, {@code null} when the value could not be read
     * @param kafka the Kafka metadata of the record, which holds the {@code outbox-id} header
     */
    @Incoming("claim-rejected")
    @Acknowledgment(Acknowledgment.Strategy.POST_PROCESSING)
    @RunOnVirtualThread
    public void onRejected(ClaimRejected event, IncomingKafkaRecordMetadata<?, ?> kafka) {
        if (event == null) {
            throw unreadable();
        }
        store(kafka, event.customerId(), event.claimId(), event.policyNumber(), InteractionOutcome.REJECTED,
                event.rejectedAt(), null);
    }

    private void store(IncomingKafkaRecordMetadata<?, ?> kafka, String customerId, java.util.UUID claimId,
            String policyNumber, InteractionOutcome outcome, java.time.Instant decidedAt,
            org.acme.api.claims.IncidentType incidentType) {
        Optional<String> header = outboxId(kafka);
        if (header.isEmpty()) {
            LOG.errorf("Claim decision of claim %s without %s header, sent to the dead-letter topic", claimId,
                    OUTBOX_ID_HEADER);
            throw new IllegalArgumentException("Missing " + OUTBOX_ID_HEADER + " header");
        }
        String outboxId = header.get();
        try {
            boolean stored = recorder.record(outboxId, customerId, claimId, policyNumber, outcome, decidedAt,
                    incidentType);
            if (!stored) {
                LOG.debugf("Duplicate message ignored, outbox-id=%s", outboxId);
            }
        } catch (RuntimeException e) {
            if (recorder.isStored(outboxId)) {
                // A concurrent delivery of the same message won the race on the unique constraint.
                return;
            }
            LOG.errorf(e, "Cannot store the interaction of claim %s", claimId);
            throw e;
        }
    }

    private static IllegalArgumentException unreadable() {
        LOG.error("Unreadable claim decision, sent to the dead-letter topic");
        return new IllegalArgumentException("Unreadable claim decision");
    }

    private static Optional<String> outboxId(IncomingKafkaRecordMetadata<?, ?> kafka) {
        return Optional.ofNullable(kafka.getHeaders().lastHeader(OUTBOX_ID_HEADER))
                .map(header -> new String(header.value(), java.nio.charset.StandardCharsets.UTF_8));
    }
}
