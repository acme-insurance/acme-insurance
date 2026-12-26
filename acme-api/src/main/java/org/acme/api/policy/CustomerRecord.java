package org.acme.api.policy;

import java.time.LocalDate;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * A row of the {@code customers} table of the Policy database, as Debezium Server writes it to {@link #TOPIC}.
 *
 * <p>
 * On a delete, {@code deleted} is true and only {@code id}, {@code sourceLsn} and {@code sourceTsMs} hold. The other
 * fields are empty defaults: do not use them.
 */
public record CustomerRecord(
        String id,
        @JsonProperty("first_name") String firstName,
        @JsonProperty("last_name") String lastName,
        @JsonProperty("customer_since") LocalDate customerSince,
        @JsonProperty("source_lsn") long sourceLsn,
        @JsonProperty("source_ts_ms") long sourceTsMs,
        @JsonProperty("__deleted") boolean deleted) {

    /**
     * The topic of the customer changes: the topic prefix {@code acme_policy}, then the table name.
     */
    public static final String TOPIC = "acme_policy.customers";
}
