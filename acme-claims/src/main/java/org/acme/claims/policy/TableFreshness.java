package org.acme.claims.policy;

import java.time.Instant;

/**
 * How fresh one read table of the Policy view is.
 *
 * @param table        the table: {@code customer}, {@code policy} or {@code coverage}
 * @param lastChangeAt the commit time in the Policy database of the last change applied, {@code null} when no change
 *                     was applied yet
 * @param lagMillis    the application clock now minus {@code lastChangeAt}, {@code null} when no change was applied
 *                     yet
 */
public record TableFreshness(String table, Instant lastChangeAt, Long lagMillis) {
}
