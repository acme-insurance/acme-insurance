package org.acme.pricing;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;

import org.apache.kafka.common.header.Header;
import org.eclipse.microprofile.reactive.messaging.Acknowledgment;
import org.eclipse.microprofile.reactive.messaging.Incoming;
import org.jboss.logging.Logger;

import io.smallrye.common.annotation.RunOnVirtualThread;
import io.smallrye.reactive.messaging.kafka.api.IncomingKafkaRecordMetadata;
import jakarta.enterprise.context.ApplicationScoped;
import io.quarkus.narayana.jta.QuarkusTransaction;
import org.acme.agentcall.ModelErrors;
import org.acme.api.claims.ClaimApproved;
import org.acme.identity.CurrentActor;
import org.acme.pricing.risk.RiskAgent;
import org.acme.pricing.risk.RiskAssessment;
import org.acme.pricing.risk.RiskEntity;
import org.acme.pricing.risk.RiskFacts;

/**
 * Stores one loss for each {@code claim-approved} message, then reassesses the risk of its policy.
 * <p>
 * The loss is stored in its own transaction. The model call runs with no transaction open, and the risk is stored in
 * a second one. A transient model error is tried again inside the consumer, see {@link ModelRetryConfig}. A model
 * that still fails leaves the loss stored and fails the message, so the connector sends it to the dead-letter topic. Delivery is at least once, so the {@code outbox-id} header is stored with a unique constraint and a message already
 * stored is skipped. A message that cannot be read, or that has no {@code outbox-id}, fails: the connector sends it
 * to the dead-letter topic.
 * <p>
 * The work runs for the person of the {@code acme-on-behalf-of} header, through {@link CurrentActor} (ADR 0019), so
 * the audit entry of the risk agent names them. A message without the header runs for nobody.
 */
@ApplicationScoped
public class ClaimApprovedConsumer {

    static final String OUTBOX_ID_HEADER = "outbox-id";
    static final String ON_BEHALF_OF_HEADER = "acme-on-behalf-of";

    private static final Logger LOG = Logger.getLogger(ClaimApprovedConsumer.class);

    private final ExposureConfig exposureConfig;
    private final RiskAgent riskAgent;
    private final ModelRetryConfig retryConfig;
    private final CurrentActor actor;

    ClaimApprovedConsumer(ExposureConfig exposureConfig, RiskAgent riskAgent, ModelRetryConfig retryConfig,
            CurrentActor actor) {
        this.actor = actor;
        this.exposureConfig = exposureConfig;
        this.riskAgent = riskAgent;
        this.retryConfig = retryConfig;
    }

    /**
     * Consumes one message: stores its loss once, then stores the risk of the policy once for the claim. The message
     * is acknowledged after both are stored.
     *
     * @param event the {@code ClaimApproved} payload, {@code null} when the value could not be read
     * @param kafka the Kafka metadata of the record, which holds the {@code outbox-id} header
     */
    @Incoming("claim-approved")
    @Acknowledgment(Acknowledgment.Strategy.POST_PROCESSING)
    @RunOnVirtualThread
    public void consume(ClaimApproved event, IncomingKafkaRecordMetadata<?, ?> kafka) {
        actor.runFor(onBehalfOf(kafka), () -> process(event, kafka));
    }

    private void process(ClaimApproved event, IncomingKafkaRecordMetadata<?, ?> kafka) {
        String outboxId = outboxId(kafka);
        validate(event);
        Optional<RiskFacts> facts = QuarkusTransaction.requiringNew().call(() -> storeLoss(outboxId, event));
        if (facts.isEmpty()) {
            return;
        }
        RiskAssessment assessment = assess(event, facts.get());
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
     * Calls the risk agent, and calls it again after a transient model error, such as a rate limit, up to
     * {@code max-attempts} times in all. Any other failure is thrown at the first attempt. The message is not
     * acknowledged meanwhile.
     */
    private RiskAssessment assess(ClaimApproved event, RiskFacts facts) {
        int attempt = 1;
        while (true) {
            try {
                return riskAgent.assess(event.claimId().toString(), facts);
            } catch (RuntimeException e) {
                if (attempt >= retryConfig.maxAttempts() || !ModelErrors.isTransient(e)) {
                    throw e;
                }
                LOG.warnf("Transient model error (%s) at attempt %d of %d, trying again", e.getClass().getSimpleName(),
                        attempt, retryConfig.maxAttempts());
                pause(e);
                attempt++;
            }
        }
    }

    private void pause(RuntimeException failure) {
        try {
            Thread.sleep(retryConfig.delay());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            failure.addSuppressed(interrupted);
            throw failure;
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

    private static String onBehalfOf(IncomingKafkaRecordMetadata<?, ?> kafka) {
        Header header = kafka.getHeaders().lastHeader(ON_BEHALF_OF_HEADER);
        if (header == null || header.value() == null || header.value().length == 0) {
            return null;
        }
        return new String(header.value(), StandardCharsets.UTF_8);
    }

    private static String outboxId(IncomingKafkaRecordMetadata<?, ?> kafka) {
        Header header = kafka.getHeaders().lastHeader(OUTBOX_ID_HEADER);
        if (header == null || header.value() == null || header.value().length == 0) {
            throw new IllegalArgumentException("Message without " + OUTBOX_ID_HEADER + " header");
        }
        return new String(header.value(), StandardCharsets.UTF_8);
    }

    private static void validate(ClaimApproved event) {
        if (event == null) {
            throw new IllegalArgumentException("Message is not a valid ClaimApproved");
        }
        if (event.claimId() == null || event.policyNumber() == null || event.customerId() == null
                || event.incidentType() == null || event.region() == null
                || event.amount() == null || event.currency() == null || event.approvedAt() == null) {
            throw new IllegalArgumentException("Message is not a valid ClaimApproved: a field is missing");
        }
    }
}
