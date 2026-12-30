package org.acme.agentcall;

/**
 * The priority of an {@link AuditedAgentCall}. A low-priority call never waits for a slot: it is shed when none is
 * free (ADR 0014).
 */
public enum Priority {

    /**
     * The call waits for a slot, as every call did before priorities existed.
     */
    NORMAL,

    /**
     * The call is shed when no slot is free or when too many low-priority calls run.
     */
    LOW
}
