package org.acme.api.policy;

import java.time.LocalDate;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * A row of the {@code coverages} table of the Policy database, as Debezium Server writes it to {@link #TOPIC}.
 *
 * <p>
 * On a delete, {@code deleted} is true and only {@code policyNumber} and {@code name}, {@code sourceLsn} and {@code sourceTsMs} hold. The other
 * fields are empty defaults: do not use them.
 */
public record CoverageRecord(
        @JsonProperty("policy_number") String policyNumber,
        String name,
        LocalDate since,
        @JsonProperty("source_lsn") long sourceLsn,
        @JsonProperty("source_ts_ms") long sourceTsMs,
        @JsonProperty("__deleted") boolean deleted) {

    /**
     * The topic of the coverage changes: the topic prefix {@code acme_policy}, then the table name.
     */
    public static final String TOPIC = "acme_policy.coverages";
}
