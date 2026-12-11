package org.acme.claims.customerview;

/**
 * Where a policy stands on a given day.
 */
public enum PolicyStatus {
    /**
     * The policy has started and not ended.
     */
    ACTIVE,
    /**
     * The policy has ended.
     */
    EXPIRED,
    /**
     * The policy starts later.
     */
    NOT_STARTED
}
