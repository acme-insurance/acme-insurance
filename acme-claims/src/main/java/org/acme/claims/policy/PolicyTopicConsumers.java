package org.acme.claims.policy;

import io.quarkus.virtual.threads.VirtualThreads;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.reactive.messaging.Acknowledgment;
import org.eclipse.microprofile.reactive.messaging.Incoming;
import org.eclipse.microprofile.reactive.messaging.Message;
import org.jboss.logging.Logger;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutorService;
import java.util.function.BiConsumer;

import io.smallrye.reactive.messaging.kafka.api.IncomingKafkaRecordMetadata;

/**
 * Keeps the read tables of the customer, policy and coverage topics (ADR 0013). Each channel handles one event at a
 * time, in topic order: the method returns a stage that completes when the event is applied, and the next event is
 * not delivered before. The work runs on a virtual thread. An event that is applied, or that changes nothing because
 * its position is not newer, is acknowledged. An event that cannot be read or applied is rejected and goes to the
 * dead-letter topic of the channel (see {@code application.properties}), and the next events are still applied.
 */
@ApplicationScoped
public class PolicyTopicConsumers {

    private static final Logger LOG = Logger.getLogger(PolicyTopicConsumers.class);

    private final PolicyChanges changes;
    private final ExecutorService executor;

    public PolicyTopicConsumers(PolicyChanges changes, @VirtualThreads ExecutorService executor) {
        this.changes = changes;
        this.executor = executor;
    }

    /**
     * Applies a customer change event.
     *
     * @param message the Kafka record
     * @return a stage that completes once the record is acknowledged or rejected
     */
    @Incoming("policy-customers")
    @Acknowledgment(Acknowledgment.Strategy.MANUAL)
    public CompletionStage<Void> onCustomer(Message<String> message) {
        return handle(message, changes::applyCustomer);
    }

    /**
     * Applies a policy change event.
     *
     * @param message the Kafka record
     * @return a stage that completes once the record is acknowledged or rejected
     */
    @Incoming("policy-policies")
    @Acknowledgment(Acknowledgment.Strategy.MANUAL)
    public CompletionStage<Void> onPolicy(Message<String> message) {
        return handle(message, changes::applyPolicy);
    }

    /**
     * Applies a coverage change event.
     *
     * @param message the Kafka record
     * @return a stage that completes once the record is acknowledged or rejected
     */
    @Incoming("policy-coverages")
    @Acknowledgment(Acknowledgment.Strategy.MANUAL)
    public CompletionStage<Void> onCoverage(Message<String> message) {
        return handle(message, changes::applyCoverage);
    }

    private CompletionStage<Void> handle(Message<String> message, BiConsumer<String, String> apply) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                String key = message.getMetadata(IncomingKafkaRecordMetadata.class).map(m -> (String) m.getKey())
                        .orElse(null);
                apply.accept(key, message.getPayload());
                return message.ack();
            } catch (RuntimeException e) {
                LOG.errorf("Policy change event rejected: %s", e.getMessage());
                return message.nack(e);
            }
        }, executor).thenCompose(stage -> stage);
    }
}
