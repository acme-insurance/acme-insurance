package org.acme.api.policy;

import java.time.LocalDate;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * A row of the {@code policies} table of the Policy database, as Debezium Server writes it to {@link #TOPIC}. The
 * {@code medical_notes} column is not captured, so it is not a field.
 *
 * <p>
 * On a delete, {@code deleted} is true and only {@code number}, {@code sourceLsn} and {@code sourceTsMs} hold. The other
 * fields are empty defaults: do not use them.
 */
public record PolicyRecord(
        String number,
        @JsonProperty("customer_id") String customerId,
        String type,
        String region,
        @JsonProperty("start_date") LocalDate startDate,
        @JsonProperty("end_date") LocalDate endDate,
        int deductible,
        int limit,
        @JsonProperty("source_lsn") long sourceLsn,
        @JsonProperty("source_ts_ms") long sourceTsMs,
        @JsonProperty("__deleted") boolean deleted) {

    /**
     * The topic of the policy changes: the topic prefix {@code acme_policy}, then the table name.
     */
    public static final String TOPIC = "acme_policy.policies";
}
