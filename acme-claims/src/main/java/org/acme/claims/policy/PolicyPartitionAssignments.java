package org.acme.claims.policy;

import io.smallrye.common.annotation.Identifier;
import io.smallrye.reactive.messaging.kafka.KafkaConsumerRebalanceListener;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Default;
import jakarta.inject.Inject;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.common.TopicPartition;
import org.eclipse.microprofile.config.Config;

import java.util.Collection;
import java.util.Set;

/**
 * Remembers which partitions of the Policy topics this instance holds (ADR 0013). After a restart the Kafka group
 * can wait for the session of the stopped consumer to end before it gives the partitions to the new one, and until
 * then the read tables stay on old facts. {@link PolicyViewReadinessCheck} keeps Claims not ready until every
 * partition of every Policy topic is assigned.
 */
@ApplicationScoped
@Default
@Identifier(PolicyPartitionAssignments.LISTENER_NAME)
public class PolicyPartitionAssignments implements KafkaConsumerRebalanceListener {

    /**
     * The name the channels use in {@code consumer-rebalance-listener.name}.
     */
    public static final String LISTENER_NAME = "policy-partitions";

    @Inject
    public PolicyPartitionAssignments(Config config) {
        throw new UnsupportedOperationException();
    }

    PolicyPartitionAssignments(Set<String> topics) {
        throw new UnsupportedOperationException();
    }

    /**
     * Records the partitions of a topic that the consumer holds.
     *
     * @param topic the topic
     * @param held the partition numbers the consumer holds now
     * @param topicPartitions the number of partitions of the topic
     */
    void assigned(String topic, Collection<Integer> held, int topicPartitions) {
        throw new UnsupportedOperationException();
    }

    /**
     * Records that the consumer no longer holds the given partitions of a topic.
     *
     * @param topic the topic
     * @param lost the partition numbers taken away
     */
    void revoked(String topic, Collection<Integer> lost) {
        throw new UnsupportedOperationException();
    }

    /**
     * Tells whether the consumers hold every partition of one topic.
     *
     * @param topic the topic
     * @return {@code true} when all its partitions are assigned
     */
    boolean isAssigned(String topic) {
        throw new UnsupportedOperationException();
    }

    /**
     * Gives the Policy topics, in a stable order.
     *
     * @return the topic names
     */
    Collection<String> topics() {
        throw new UnsupportedOperationException();
    }

    @Override
    public void onPartitionsAssigned(Consumer<?, ?> consumer, Collection<TopicPartition> partitions) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void onPartitionsRevoked(Consumer<?, ?> consumer, Collection<TopicPartition> partitions) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void onPartitionsLost(Consumer<?, ?> consumer, Collection<TopicPartition> partitions) {
        throw new UnsupportedOperationException();
    }
}
