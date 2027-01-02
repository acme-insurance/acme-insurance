package org.acme.crm;

import io.smallrye.common.annotation.RunOnVirtualThread;
import io.smallrye.reactive.messaging.kafka.api.IncomingKafkaRecordMetadata;
import jakarta.enterprise.context.ApplicationScoped;
import org.acme.api.claims.ClaimApproved;
import org.acme.api.claims.ClaimRejected;
import org.acme.identity.CurrentActor;
import org.eclipse.microprofile.reactive.messaging.Acknowledgment;
import org.eclipse.microprofile.reactive.messaging.Incoming;
import org.jboss.logging.Logger;

import java.util.Optional;

/**
 * Consumes the claim decisions of the Claims application. A message is acknowledged when the method returns, once the
 * interaction is stored. A message that cannot be read or stored makes the method throw, and the recorder logs the failed step: it is nacked and goes to the
 * dead-letter topic of its channel (see {@code application.properties}).
 */
@ApplicationScoped
public class DecidedClaimConsumer {

    private static final Logger LOG = Logger.getLogger(DecidedClaimConsumer.class);
    private static final String OUTBOX_ID_HEADER = "outbox-id";
    private static final String ON_BEHALF_OF_HEADER = "acme-on-behalf-of";

    private final DecidedClaimRecorder recorder;
    private final CurrentActor actor;

    DecidedClaimConsumer(DecidedClaimRecorder recorder, CurrentActor actor) {
        this.recorder = recorder;
        this.actor = actor;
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
        actor.runFor(header(kafka, ON_BEHALF_OF_HEADER).orElse(null),
                () -> store(kafka, event.customerId(), event.claimId(), event.policyNumber(),
                        InteractionOutcome.APPROVED, event.approvedAt(), event.incidentType()));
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
        boolean stored = recorder.record(outboxId, customerId, claimId, policyNumber, outcome, decidedAt,
                incidentType);
        if (!stored) {
            LOG.debugf("Duplicate message ignored, outbox-id=%s", outboxId);
        }
    }

    private static IllegalArgumentException unreadable() {
        LOG.error("Unreadable claim decision, sent to the dead-letter topic");
        return new IllegalArgumentException("Unreadable claim decision");
    }

    private static Optional<String> outboxId(IncomingKafkaRecordMetadata<?, ?> kafka) {
        return header(kafka, OUTBOX_ID_HEADER);
    }

    private static Optional<String> header(IncomingKafkaRecordMetadata<?, ?> kafka, String name) {
        return Optional.ofNullable(kafka.getHeaders().lastHeader(name))
                .map(header -> new String(header.value(), java.nio.charset.StandardCharsets.UTF_8));
    }
}
