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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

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

    private static final List<String> CHANNELS = List.of("policy-customers", "policy-policies", "policy-coverages");

    private final Set<String> topics;
    private final Map<String, Set<Integer>> held = new ConcurrentHashMap<>();
    private final Map<String, Integer> sizes = new ConcurrentHashMap<>();

    @Inject
    public PolicyPartitionAssignments(Config config) {
        this(topicsOf(config));
    }

    private static Set<String> topicsOf(Config config) {
        return CHANNELS.stream()
                .map(channel -> config.getValue("mp.messaging.incoming." + channel + ".topic", String.class))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    PolicyPartitionAssignments(PolicyConfig config) {
        throw new UnsupportedOperationException();
    }

    PolicyPartitionAssignments(Set<String> topics) {
        this.topics = new TreeSet<>(topics);
    }

    /**
     * Records the partitions of a topic that the consumer holds.
     *
     * @param topic the topic
     * @param partitions the partition numbers the consumer holds now
     * @param topicPartitions the number of partitions of the topic
     */
    void assigned(String topic, Collection<Integer> partitions, int topicPartitions) {
        sizes.put(topic, topicPartitions);
        held.put(topic, Set.copyOf(partitions));
    }

    /**
     * Records that the consumer no longer holds the given partitions of a topic.
     *
     * @param topic the topic
     * @param lost the partition numbers taken away
     */
    void revoked(String topic, Collection<Integer> lost) {
        held.computeIfPresent(topic, (key, current) -> current.stream().filter(p -> !lost.contains(p))
                .collect(Collectors.toUnmodifiableSet()));
    }

    /**
     * Tells whether the consumers hold every partition of one topic.
     *
     * @param topic the topic
     * @return {@code true} when all its partitions are assigned
     */
    boolean isAssigned(String topic) {
        Set<Integer> current = held.getOrDefault(topic, Set.of());
        return !current.isEmpty() && current.size() == sizes.getOrDefault(topic, Integer.MAX_VALUE);
    }

    /**
     * Gives the Policy topics, in a stable order.
     *
     * @return the topic names
     */
    Collection<String> topics() {
        return topics;
    }

    @Override
    public void onPartitionsAssigned(Consumer<?, ?> consumer, Collection<TopicPartition> partitions) {
        for (String topic : topics) {
            Set<Integer> mine = numbers(topic, partitions);
            if (!mine.isEmpty()) {
                Set<Integer> all = new java.util.HashSet<>(held.getOrDefault(topic, Set.of()));
                all.addAll(mine);
                assigned(topic, all, consumer.partitionsFor(topic).size());
            }
        }
    }

    @Override
    public void onPartitionsRevoked(Consumer<?, ?> consumer, Collection<TopicPartition> partitions) {
        topics.forEach(topic -> revoked(topic, numbers(topic, partitions)));
    }

    @Override
    public void onPartitionsLost(Consumer<?, ?> consumer, Collection<TopicPartition> partitions) {
        onPartitionsRevoked(consumer, partitions);
    }

    private static Set<Integer> numbers(String topic, Collection<TopicPartition> partitions) {
        return partitions.stream().filter(p -> p.topic().equals(topic)).map(TopicPartition::partition)
                .collect(Collectors.toUnmodifiableSet());
    }
}
