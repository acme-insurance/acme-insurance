package org.acme.agentusage;

import java.time.Instant;
import java.util.List;

/**
 * Totals of the {@code agent-call} entries of the audit log, per actor.
 */
public interface AgentUsageReport {

    /**
     * Totals the {@code agent-call} entries recorded in a time window.
     *
     * @param from the start of the window, included
     * @param to the end of the window, excluded
     * @return one total per actor sorted by actor name, empty when no entry is in the window
     */
    List<AgentUsage> between(Instant from, Instant to);

    /**
     * Sums the input and output tokens of the {@code agent-call} entries of one subject. An entry without usage
     * counts as zero.
     *
     * @param subject the subject of the entries, for example a claim id
     * @return the tokens spent, zero when the subject has no entry
     */
    long tokensOf(String subject);
}
