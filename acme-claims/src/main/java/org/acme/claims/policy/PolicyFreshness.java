package org.acme.claims.policy;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Tells how fresh the read tables of the Policy view are (ADR 0013).
 */
@ApplicationScoped
public class PolicyFreshness {

    private static final String LAST_CHANGE_FIRST = "order by sourceLsn desc";

    private final PolicyConfig config;
    private final Clock clock;

    public PolicyFreshness(PolicyConfig config, Clock clock) {
        this.config = config;
        this.clock = clock;
    }

    /**
     * Gives the commit time of the last change applied to the row of a policy.
     *
     * @param policyNumber the policy number
     * @return the commit time, empty in {@code fake} mode or when the policy has no row
     */
    @Transactional
    public Optional<Instant> commitTimeOf(String policyNumber) {
        if (config.source() != PolicySource.VIEW || policyNumber == null) {
            return Optional.empty();
        }
        return PolicyRow.findByNumber(policyNumber).map(row -> Instant.ofEpochMilli(row.sourceTsMs));
    }

    /**
     * Reports the freshness of the customer, policy and coverage tables, in this order.
     *
     * @return one entry per table
     */
    @Transactional
    public List<TableFreshness> tables() {
        Instant now = clock.instant();
        return List.of(
                of("customer", now, CustomerRow.<CustomerRow>find(LAST_CHANGE_FIRST).firstResultOptional()
                        .map(row -> row.sourceTsMs)),
                of("policy", now, PolicyRow.<PolicyRow>find(LAST_CHANGE_FIRST).firstResultOptional()
                        .map(row -> row.sourceTsMs)),
                of("coverage", now, CoverageRow.<CoverageRow>find(LAST_CHANGE_FIRST).firstResultOptional()
                        .map(row -> row.sourceTsMs)));
    }

    private static TableFreshness of(String table, Instant now, Optional<Long> commitMillis) {
        return commitMillis.map(Instant::ofEpochMilli)
                .map(commit -> new TableFreshness(table, commit, Duration.between(commit, now).toMillis()))
                .orElseGet(() -> new TableFreshness(table, null, null));
    }
}
