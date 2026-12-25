package org.acme.api.policy;

import java.time.LocalDate;

/**
 * A row of the {@code policies} table of the Policy database, as Debezium Server writes it to {@link #TOPIC}. The
 * {@code medical_notes} column is not captured, so it is not a field.
 */
public record PolicyRecord(
        String number,
        String customerId,
        String type,
        String region,
        LocalDate startDate,
        LocalDate endDate,
        int deductible,
        int limit,
        long sourceLsn,
        long sourceTsMs) {

    /**
     * The topic of the policy changes: the topic prefix {@code acme_policy}, then the table name.
     */
    public static final String TOPIC = "acme_policy.policies";
}
