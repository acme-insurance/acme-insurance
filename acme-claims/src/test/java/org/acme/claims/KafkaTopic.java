package org.acme.claims;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.eclipse.microprofile.config.ConfigProvider;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Reads a Kafka topic from the beginning, on the broker of the Dev Services. Test helper.
 */
public final class KafkaTopic {

    private static final Duration READ_TIMEOUT = Duration.ofSeconds(10);

    private KafkaTopic() {
    }

    /**
     * Reads what the topic holds now: every record up to the end offsets taken when the call starts. Returns as soon
     * as those records are read, so a record still on its way is not waited for: wrap the call in {@code await()}
     * to wait for one.
     *
     * @param topic the topic name
     * @param key   only the records with this key are returned
     * @return the records with that key, empty when there are none
     */
    public static List<ConsumerRecord<String, String>> recordsWithKey(String topic, String key) {
        return records(topic, record -> key.equals(record.key()));
    }

    /**
     * Reads what the topic holds now, like {@link #recordsWithKey}, and keeps the records that match.
     *
     * @param topic   the topic name
     * @param matches tells which records to return
     * @return the matching records, empty when there are none
     */
    public static List<ConsumerRecord<String, String>> records(String topic,
            Predicate<ConsumerRecord<String, String>> matches) {
        return records(topic, matches, ConfigProvider.getConfig().getValue("kafka.bootstrap.servers", String.class),
                READ_TIMEOUT);
    }

    /**
     * Reads the topic like {@link #records(String, Predicate)}, on the given broker and within the given time. A
     * read that fails or does not reach the end offsets in time throws an {@link AssertionError}, which
     * {@code await().untilAsserted(...)} retries until its own timeout.
     */
    static List<ConsumerRecord<String, String>> records(String topic,
            Predicate<ConsumerRecord<String, String>> matches, String bootstrapServers, Duration readTimeout) {
        Map<String, Object> config = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers,
                ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false,
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        List<ConsumerRecord<String, String>> found = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(config)) {
            List<TopicPartition> partitions = consumer.partitionsFor(topic, readTimeout).stream()
                    .map(info -> new TopicPartition(topic, info.partition()))
                    .toList();
            if (partitions.isEmpty()) {
                return found;
            }
            consumer.assign(partitions);
            consumer.seekToBeginning(partitions);
            Map<TopicPartition, Long> ends = consumer.endOffsets(partitions, readTimeout);
            long deadline = System.nanoTime() + readTimeout.toNanos();
            while (!readToTheEnd(consumer, ends)) {
                if (System.nanoTime() > deadline) {
                    throw new AssertionError("Could not read topic " + topic + " to its end offsets in " + readTimeout);
                }
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(100))) {
                    long end = ends.get(new TopicPartition(topic, record.partition()));
                    if (record.offset() < end && matches.test(record)) {
                        found.add(record);
                    }
                }
            }
        } catch (KafkaException e) {
            throw new AssertionError("Could not read topic " + topic + " to its end offsets: " + e.getMessage(), e);
        }
        return found;
    }

    private static boolean readToTheEnd(KafkaConsumer<String, String> consumer, Map<TopicPartition, Long> ends) {
        return ends.entrySet().stream().allMatch(end -> consumer.position(end.getKey()) >= end.getValue());
    }
}
