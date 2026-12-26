package org.acme.claims.policy;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import org.acme.api.policy.CoverageRecord;
import org.acme.api.policy.CustomerRecord;
import org.acme.api.policy.PolicyRecord;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Reads the change events of the Policy topics and applies them to the read tables, one transaction per event. An
 * event that cannot be read makes the method throw, so that the consumer rejects it. The messages never go in an
 * exception message or a log: they hold personal data.
 */
@ApplicationScoped
public class PolicyChanges {

    private static final String LSN_FIELD = "source_lsn";

    private final ObjectMapper mapper;

    public PolicyChanges(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * Applies a policy change event.
     *
     * @param key   the Kafka key, {@code null} when the record has none
     * @param value the Kafka value, {@code null} when the record has none
     * @throws IllegalArgumentException when the event cannot be read
     */
    @Transactional
    public void applyPolicy(String key, String value) {
        PolicyRecord record = read(key, value, PolicyRecord.class);
        require(record.number());
        PolicyRow.apply(record);
    }

    /**
     * Applies a coverage change event.
     *
     * @param key   the Kafka key, {@code null} when the record has none
     * @param value the Kafka value, {@code null} when the record has none
     * @throws IllegalArgumentException when the event cannot be read
     */
    @Transactional
    public void applyCoverage(String key, String value) {
        CoverageRecord record = read(key, value, CoverageRecord.class);
        require(record.policyNumber());
        require(record.name());
        CoverageRow.apply(record);
    }

    /**
     * Applies a customer change event.
     *
     * @param key   the Kafka key, {@code null} when the record has none
     * @param value the Kafka value, {@code null} when the record has none
     * @throws IllegalArgumentException when the event cannot be read
     */
    @Transactional
    public void applyCustomer(String key, String value) {
        CustomerRecord record = read(key, value, CustomerRecord.class);
        require(record.id());
        CustomerRow.apply(record);
    }

    private <T> T read(String key, String value, Class<T> type) {
        if (key == null) {
            throw new IllegalArgumentException("The event has no key");
        }
        if (value == null) {
            throw new IllegalArgumentException("The event has no value");
        }
        try {
            JsonNode tree = mapper.readTree(value);
            if (!tree.isObject() || !tree.path(LSN_FIELD).isIntegralNumber()) {
                throw new IllegalArgumentException("The event has no " + LSN_FIELD);
            }
            return mapper.treeToValue(tree, type);
        } catch (RuntimeException e) {
            if (e instanceof IllegalArgumentException) {
                throw e;
            }
            // The Jackson message can quote the value: keep the exception type only.
            throw new IllegalArgumentException("The event does not map to " + type.getSimpleName() + " ("
                    + e.getClass().getSimpleName() + ")");
        }
    }

    private static void require(String primaryKeyPart) {
        if (primaryKeyPart == null || primaryKeyPart.isBlank()) {
            throw new IllegalArgumentException("The event has no primary key");
        }
    }
}
