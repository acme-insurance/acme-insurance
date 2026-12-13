package org.acme.audit;

import java.util.List;

/**
 * Append-only audit log: who did what to which subject, and when. Entries can be recorded and read, never changed
 * or removed.
 */
public interface AuditLog {

    /**
     * Records one entry. Joins the transaction of the caller, or runs in its own when there is none.
     *
     * @param subject the id of what the entry is about (for Acme, the claim id), not blank
     * @param actor who acted, not blank
     * @param action what was done, not blank
     * @param details JSON text that is stored and returned unchanged, not null
     * @throws IllegalArgumentException when the subject, actor or action is blank, or the details are null
     */
    void record(String subject, String actor, String action, String details);

    /**
     * Lists the entries of one subject.
     *
     * @param subject the subject id
     * @return the entries in the order they were recorded, empty when there are none
     */
    List<AuditEntry> entriesOf(String subject);
}
