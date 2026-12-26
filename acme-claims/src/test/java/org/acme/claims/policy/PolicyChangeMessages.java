package org.acme.claims.policy;

import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.eclipse.microprofile.config.ConfigProvider;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Publishes Policy change events on the Kafka of the Dev Services, in the shape Debezium Server writes them: JSON keys
 * and values, dates as days since 1970-01-01. Test helper.
 */
final class PolicyChangeMessages {

    static final String POLICY_TOPIC = "acme_policy.policies";
    static final String COVERAGE_TOPIC = "acme_policy.coverages";
    static final String CUSTOMER_TOPIC = "acme_policy.customers";
    static final String DEAD_LETTER_TOPIC = "acme.policy.dead-letter";

    private PolicyChangeMessages() {
    }

    static String policy(String number, String customerId, int deductible, long lsn) {
        return """
                {"number":"%s","customer_id":"%s","type":"CAR","region":"FR-69","start_date":%d,"end_date":%d,
                "deductible":%d,"limit":18000,"source_lsn":%d,"source_ts_ms":1760000000000,"__deleted":"false"}"""
                .formatted(number, customerId, days("2024-05-01"), days("2027-04-30"), deductible, lsn);
    }

    static String policyDelete(String number, long lsn) {
        return """
                {"number":"%s","customer_id":"","type":"","region":"","start_date":0,"end_date":0,
                "deductible":0,"limit":0,"source_lsn":%d,"source_ts_ms":1760000000000,"__deleted":"true"}"""
                .formatted(number, lsn);
    }

    static String coverage(String policyNumber, String name, String since, long lsn) {
        return """
                {"policy_number":"%s","name":"%s","since":%d,"source_lsn":%d,"source_ts_ms":1760000000000,
                "__deleted":"false"}""".formatted(policyNumber, name, days(since), lsn);
    }

    static String coverageDelete(String policyNumber, String name, long lsn) {
        return """
                {"policy_number":"%s","name":"%s","since":0,"source_lsn":%d,"source_ts_ms":1760000000000,
                "__deleted":"true"}""".formatted(policyNumber, name, lsn);
    }

    static String coverageKey(String policyNumber, String name) {
        return "{\"policy_number\":\"%s\",\"name\":\"%s\"}".formatted(policyNumber, name);
    }

    static String customer(String id, String firstName, String lastName, long lsn) {
        return """
                {"id":"%s","first_name":"%s","last_name":"%s","customer_since":%d,"source_lsn":%d,
                "source_ts_ms":1760000000000,"__deleted":"false"}""".formatted(id, firstName, lastName,
                days("2014-03-01"), lsn);
    }

    /**
     * The key of a record whose key is a single value, as Debezium writes it: a JSON string.
     */
    static String key(String value) {
        return "\"" + value + "\"";
    }

    private static long days(String date) {
        return LocalDate.parse(date).toEpochDay();
    }

    /**
     * Sends records in the given order to one topic and waits until the broker has them. A null key or value is sent
     * as null.
     */
    static void publish(String topic, String key, String json) {
        publishAll(topic, List.<String[]>of(new String[] { key, json }));
    }

    /**
     * Sends the {@code {key, value}} pairs in order to one topic.
     */
    static void publishAll(String topic, Iterable<String[]> records) {
        Map<String, Object> config = Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG,
                ConfigProvider.getConfig().getValue("kafka.bootstrap.servers", String.class),
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.MAX_IN_FLIGHT_REQUESTS_PER_CONNECTION, 1);
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(config)) {
            for (String[] record : records) {
                producer.send(new ProducerRecord<>(topic, record[0], record[1]));
            }
            producer.flush();
        }
    }
}
