package org.acme.claims.policy;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.acme.claims.policy.PolicyChangeMessages.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * The read tables of the customer, policy and coverage topics. Every test publishes a last policy, its marker, and
 * waits for it: the consumer of a topic handles one event at a time in topic order, so the events before the marker
 * are applied when the marker is.
 */
@QuarkusTest
class PolicyReadTablesTest {

    private static final Duration WAIT = Duration.ofSeconds(60);

    @ConfigProperty(name = "acme.policy.dead-letter-topic")
    String deadLetterTopic;

    private static <T> T read(Supplier<T> query) {
        return QuarkusTransaction.requiringNew().call(query::get);
    }

    private static void waitForMarker(String number) {
        await().atMost(WAIT).untilAsserted(() -> assertThat(read(() -> PolicyRow.findByNumber(number))).isPresent());
    }

    private static String marker() {
        return "MARK-" + UUID.randomUUID();
    }

    private static void publishMarker(String number) {
        publish(POLICY_TOPIC, key(number), policy(number, "C-0", 0, 1));
    }

    @Test
    void ac1MarieCustomerPolicyAndTwoCoveragesAreInTheReadTables() {
        publish(CUSTOMER_TOPIC, key("C-1001"), customer("C-1001", "Marie", "Laurent", 100));
        publish(POLICY_TOPIC, key("CAR-2024-0042"), policy("CAR-2024-0042", "C-1001", 300, 101));
        publishAll(COVERAGE_TOPIC, List.of(
                new String[] { coverageKey("CAR-2024-0042", "THIRD_PARTY"),
                        coverage("CAR-2024-0042", "THIRD_PARTY", "2024-05-01", 102) },
                new String[] { coverageKey("CAR-2024-0042", "COMPREHENSIVE"),
                        coverage("CAR-2024-0042", "COMPREHENSIVE", "2026-10-30", 103) }));

        await().atMost(WAIT).untilAsserted(() -> {
            assertThat(read(() -> CustomerRow.findByCustomerId("C-1001"))).hasValueSatisfying(customer -> {
                assertThat(customer.firstName).isEqualTo("Marie");
                assertThat(customer.lastName).isEqualTo("Laurent");
                assertThat(customer.customerSince).isEqualTo(LocalDate.of(2014, 3, 1));
            });
            assertThat(read(() -> PolicyRow.findByNumber("CAR-2024-0042"))).hasValueSatisfying(policy -> {
                assertThat(policy.customerId).isEqualTo("C-1001");
                assertThat(policy.deductible).isEqualTo(300);
                assertThat(policy.coverLimit).isEqualTo(18000);
                assertThat(policy.startDate).isEqualTo(LocalDate.of(2024, 5, 1));
                assertThat(policy.sourceLsn).isEqualTo(101);
            });
            assertThat(read(() -> CoverageRow.listForPolicy("CAR-2024-0042"))).extracting(row -> row.name)
                    .containsExactlyInAnyOrder("THIRD_PARTY", "COMPREHENSIVE");
        });
    }

    @Test
    void aCoverageCanArriveBeforeItsPolicy() {
        String number = "EARLY-" + UUID.randomUUID();
        publish(COVERAGE_TOPIC, coverageKey(number, "HAIL"), coverage(number, "HAIL", "2026-01-01", 10));

        await().atMost(WAIT).untilAsserted(
                () -> assertThat(read(() -> CoverageRow.findByKey(number, "HAIL"))).isPresent());
        assertThat(read(() -> PolicyRow.findByNumber(number))).isEmpty();
    }

    @Test
    void ac2AnEventWithAnOlderLsnLeavesTheStoredPolicyUnchanged() {
        String number = "STALE-" + UUID.randomUUID();
        String marker = marker();
        publish(POLICY_TOPIC, key(number), policy(number, "C-1", 300, 500));
        publish(POLICY_TOPIC, key(number), policy(number, "C-1", 999, 400));
        publish(POLICY_TOPIC, key(number), policy(number, "C-1", 999, 500));
        publishMarker(marker);

        waitForMarker(marker);
        assertThat(read(() -> PolicyRow.findByNumber(number))).hasValueSatisfying(policy -> {
            assertThat(policy.deductible).isEqualTo(300);
            assertThat(policy.sourceLsn).isEqualTo(500);
        });
    }

    @Test
    void aNewerLsnUpdatesThePolicy() {
        String number = "NEWER-" + UUID.randomUUID();
        publish(POLICY_TOPIC, key(number), policy(number, "C-1", 300, 500));
        publish(POLICY_TOPIC, key(number), policy(number, "C-1", 450, 600));

        await().atMost(WAIT).untilAsserted(() -> assertThat(read(() -> PolicyRow.findByNumber(number)))
                .hasValueSatisfying(policy -> assertThat(policy.deductible).isEqualTo(450)));
    }

    @Test
    void ac3ADeleteEventRemovesOnlyThatCoverage() {
        String number = "DEL-" + UUID.randomUUID();
        String marker = marker();
        publish(POLICY_TOPIC, key(number), policy(number, "C-1", 300, 10));
        publishAll(COVERAGE_TOPIC, List.of(
                new String[] { coverageKey(number, "FIRE"), coverage(number, "FIRE", "2020-01-01", 11) },
                new String[] { coverageKey(number, "STORM"), coverage(number, "STORM", "2020-01-01", 12) }));
        await().atMost(WAIT).untilAsserted(
                () -> assertThat(read(() -> CoverageRow.listForPolicy(number))).hasSize(2));

        publish(COVERAGE_TOPIC, coverageKey(number, "FIRE"), coverageDelete(number, "FIRE", 20));
        publishMarker(marker);

        await().atMost(WAIT).untilAsserted(() -> assertThat(read(() -> CoverageRow.findByKey(number, "FIRE")))
                .isEmpty());
        assertThat(read(() -> CoverageRow.listForPolicy(number))).extracting(row -> row.name).containsExactly("STORM");
        assertThat(read(() -> PolicyRow.findByNumber(number))).isPresent();
    }

    @Test
    void aDeleteForAMissingRowChangesNothing() {
        String number = "GONE-" + UUID.randomUUID();
        String marker = marker();
        publish(COVERAGE_TOPIC, coverageKey(number, "FIRE"), coverageDelete(number, "FIRE", 20));
        publish(POLICY_TOPIC, key(number), policyDelete(number, 21));
        publishMarker(marker);

        waitForMarker(marker);
        assertThat(read(() -> CoverageRow.listForPolicy(number))).isEmpty();
        assertThat(read(() -> PolicyRow.findByNumber(number))).isEmpty();
    }

    @Test
    void ac5ADeleteEventWithAnOlderLsnLeavesTheCoverage() {
        String number = "KEEP-" + UUID.randomUUID();
        String marker = marker();
        publish(COVERAGE_TOPIC, coverageKey(number, "FIRE"), coverage(number, "FIRE", "2020-01-01", 50));
        await().atMost(WAIT).untilAsserted(
                () -> assertThat(read(() -> CoverageRow.findByKey(number, "FIRE"))).isPresent());

        publish(COVERAGE_TOPIC, coverageKey(number, "FIRE"), coverageDelete(number, "FIRE", 40));
        publish(COVERAGE_TOPIC, coverageKey(number, "FIRE"), coverageDelete(number, "FIRE", 50));
        publish(COVERAGE_TOPIC, coverageKey(number, "MARK"), coverage(number, "MARK", "2020-01-01", 1));

        await().atMost(WAIT).untilAsserted(
                () -> assertThat(read(() -> CoverageRow.findByKey(number, "MARK"))).isPresent());
        assertThat(read(() -> CoverageRow.findByKey(number, "FIRE"))).isPresent();
    }

    @Test
    void anUpdateAndItsDeleteAreHandledInTopicOrder() {
        // Each key gets an update then its delete. When events of a topic run at the same time, a delete can be
        // handled before its update, and the row stays.
        String prefix = "ORDER-" + UUID.randomUUID() + "-";
        String marker = marker();
        List<String[]> events = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            String number = prefix + i;
            events.add(new String[] { key(number), policy(number, "C-1", 300, 1000 + 2L * i) });
            events.add(new String[] { key(number), policyDelete(number, 1001 + 2L * i) });
        }
        publishAll(POLICY_TOPIC, events);
        publishMarker(marker);

        waitForMarker(marker);
        for (int i = 0; i < 100; i++) {
            String number = prefix + i;
            assertThat(read(() -> PolicyRow.findByNumber(number))).as(number).isEmpty();
        }
    }

    @Test
    void ac4AnEventThatCannotBeReadGoesToTheDeadLetterTopicAndTheNextEventsAreApplied() {
        String id = UUID.randomUUID().toString();
        String nextNumber = "NEXT-" + id;
        String noKeyNumber = "NOKEY-" + id;
        String noLsnNumber = "NOLSN-" + id;
        String badTypeNumber = "BADTYPE-" + id;
        String notJsonNumber = "NOTJSON-" + id;
        String nullValueNumber = "NULLVALUE-" + id;
        String noLsn = policy(noLsnNumber, "C-1", 1, 1).replace("\"source_lsn\":1,", "");
        String badType = policy(badTypeNumber, "C-1", 1, 1).replace("\"deductible\":1", "\"deductible\":\"many\"");

        publishAll(POLICY_TOPIC, java.util.Arrays.<String[]>asList(
                new String[] { key(notJsonNumber), "this is not json" },
                new String[] { key(nullValueNumber), null },
                new String[] { null, policy(noKeyNumber, "C-1", 1, 1) },
                new String[] { key(noLsnNumber), noLsn },
                new String[] { key(badTypeNumber), badType },
                new String[] { key(nextNumber), policy(nextNumber, "C-1", 300, 1) }));

        // Only the records that carry this test's id count: the dead-letter topic also holds the records of the
        // other test classes. The key is null for one event, so the id is looked for in the key and in the value.
        await().atMost(WAIT).untilAsserted(() -> {
            List<ConsumerRecord<String, String>> dead = org.acme.claims.KafkaTopic.records(deadLetterTopic,
                    record -> (record.key() != null && record.key().contains(id))
                            || (record.value() != null && record.value().contains(id)));
            assertThat(dead).extracting(ConsumerRecord::key).containsExactlyInAnyOrder(key(notJsonNumber),
                    key(nullValueNumber), null, key(noLsnNumber), key(badTypeNumber));
        });
        waitForMarker(nextNumber);
        for (String number : List.of(noKeyNumber, noLsnNumber, badTypeNumber, notJsonNumber, nullValueNumber)) {
            Optional<PolicyRow> row = read(() -> PolicyRow.findByNumber(number));
            assertThat(row).as(number).isEmpty();
        }
    }
}
