package org.acme.pricing;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.eclipse.microprofile.reactive.messaging.Acknowledgment;
import org.eclipse.microprofile.reactive.messaging.Incoming;
import org.jboss.logging.Logger;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import io.smallrye.common.annotation.RunOnVirtualThread;
import io.smallrye.reactive.messaging.kafka.api.IncomingKafkaRecordMetadata;
import jakarta.enterprise.context.ApplicationScoped;
import io.quarkus.narayana.jta.QuarkusTransaction;
import org.acme.api.claims.ClaimApproved;
import org.acme.pricing.risk.RiskAgent;
import org.acme.pricing.risk.RiskAssessment;
import org.acme.pricing.risk.RiskEntity;
import org.acme.pricing.risk.RiskFacts;

/**
 * Stores one loss for each {@code claim-approved} message, then reassesses the risk of its policy.
 * <p>
 * The loss is stored in its own transaction. The model call runs with no transaction open, and the risk is stored in
 * a second one. A model that fails leaves the loss stored and fails the message, so the connector sends it to the
 * dead-letter topic. Delivery is at least once, so the {@code outbox-id} header is stored with a unique constraint and a message already
 * stored is skipped. A message that cannot be read, or that has no {@code outbox-id}, fails: the connector sends it
 * to the dead-letter topic.
 */
@ApplicationScoped
public class ClaimApprovedConsumer {

    static final String OUTBOX_ID_HEADER = "outbox-id";

    private static final Logger LOG = Logger.getLogger(ClaimApprovedConsumer.class);

    private final ObjectMapper mapper;
    private final ExposureConfig exposureConfig;
    private final RiskAgent riskAgent;

    ClaimApprovedConsumer(ObjectMapper mapper, ExposureConfig exposureConfig, RiskAgent riskAgent) {
        this.mapper = mapper;
        this.exposureConfig = exposureConfig;
        this.riskAgent = riskAgent;
    }

    /**
     * Consumes one message: stores its loss once, then stores the risk of the policy once for the claim. The message
     * is acknowledged after both are stored.
     *
     * @param record the Kafka record
     */
    @Incoming("claim-approved")
    @Acknowledgment(Acknowledgment.Strategy.POST_PROCESSING)
    @RunOnVirtualThread
    public void consume(ConsumerRecord<String, String> record) {
        String outboxId = outboxId(record);
        ClaimApproved event = parse(record.value());
        Optional<RiskFacts> facts = QuarkusTransaction.requiringNew().call(() -> storeLoss(outboxId, event));
        if (facts.isEmpty()) {
            return;
        }
        RiskAssessment assessment = riskAgent.assess(event.claimId().toString(), facts.get());
        RiskEntity risk = new RiskEntity();
        risk.claimId = event.claimId();
        risk.policyNumber = event.policyNumber();
        risk.level = assessment.level();
        risk.rationale = assessment.rationale();
        risk.assessedAt = Instant.now();
        boolean stored = QuarkusTransaction.requiringNew().call(risk::insertIfAbsent);
        if (!stored) {
            LOG.debugf("Risk of message %s already stored, skipped", outboxId);
        }
    }

    /**
     * Stores the loss, then reads the facts the risk agent needs. Returns no facts when the claim already has a risk,
     * so a repeated message costs no model call.
     */
    private Optional<RiskFacts> storeLoss(String outboxId, ClaimApproved event) {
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
        if (RiskEntity.existsByClaimId(event.claimId())) {
            return Optional.empty();
        }
        LossEntity.Exposure exposure = LossEntity.exposure(event.region(), event.incidentType(),
                Instant.now().minus(exposureConfig.exposurePeriod()));
        return Optional.of(new RiskFacts(event.incidentType(), event.region(), exposure.losses(), exposure.total(),
                LossEntity.countByPolicyNumber(event.policyNumber())));
    }

    /**
     * Consumes one typed message.
     *
     * @param event the payload, {@code null} when the value could not be read
     * @param kafka the Kafka metadata, which holds the {@code outbox-id} header
     */
    public void consume(ClaimApproved event, IncomingKafkaRecordMetadata<?, ?> kafka) {
        throw new UnsupportedOperationException();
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
