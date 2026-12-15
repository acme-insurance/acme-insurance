package org.acme.pricing;

import java.nio.charset.StandardCharsets;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.eclipse.microprofile.reactive.messaging.Acknowledgment;
import org.eclipse.microprofile.reactive.messaging.Incoming;
import org.jboss.logging.Logger;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import org.acme.api.claims.ClaimApproved;

/**
 * Stores one loss for each {@code claim-approved} message.
 * <p>
 * Delivery is at least once, so the {@code outbox-id} header is stored with a unique constraint and a message already
 * stored is skipped. A message that cannot be read, or that has no {@code outbox-id}, fails: the connector sends it
 * to the dead-letter topic.
 */
@ApplicationScoped
public class ClaimApprovedConsumer {

    static final String OUTBOX_ID_HEADER = "outbox-id";

    private static final Logger LOG = Logger.getLogger(ClaimApprovedConsumer.class);

    private final ObjectMapper mapper;

    ClaimApprovedConsumer(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * Consumes one message and stores its loss, once. The message is acknowledged after the loss is stored.
     *
     * @param record the Kafka record
     */
    @Incoming("claim-approved")
    @Acknowledgment(Acknowledgment.Strategy.POST_PROCESSING)
    @RunOnVirtualThread
    @Transactional
    public void consume(ConsumerRecord<String, String> record) {
        String outboxId = outboxId(record);
        ClaimApproved event = parse(record.value());
        LossEntity loss = new LossEntity();
        loss.outboxId = outboxId;
        loss.claimId = event.claimId();
        loss.policyNumber = event.policyNumber();
        loss.customerId = event.customerId();
        loss.amount = event.amount();
        loss.currency = event.currency();
        loss.approvedAt = event.approvedAt();
        loss.incidentType = event.incidentType();
        loss.region = event.region();
        if (!loss.insertIfAbsent()) {
            LOG.debugf("Message %s already stored, skipped", outboxId);
        }
    }

    private static String outboxId(ConsumerRecord<String, String> record) {
        Header header = record.headers().lastHeader(OUTBOX_ID_HEADER);
        if (header == null || header.value() == null || header.value().length == 0) {
            throw new IllegalArgumentException("Message without " + OUTBOX_ID_HEADER + " header");
        }
        return new String(header.value(), StandardCharsets.UTF_8);
    }

    private ClaimApproved parse(String json) {
        ClaimApproved event;
        try {
            event = mapper.readValue(json, ClaimApproved.class);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("Message is not a valid ClaimApproved", e);
        }
        if (event == null || event.claimId() == null || event.policyNumber() == null || event.customerId() == null
                || event.incidentType() == null || event.region() == null
                || event.amount() == null || event.currency() == null || event.approvedAt() == null) {
            throw new IllegalArgumentException("Message is not a valid ClaimApproved: a field is missing");
        }
        return event;
    }
}
