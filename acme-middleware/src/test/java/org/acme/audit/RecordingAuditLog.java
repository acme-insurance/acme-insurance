package org.acme.audit;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * In-memory audit log for unit tests. It can be told to fail on write.
 */
public class RecordingAuditLog implements AuditLog {

    private final List<AuditEntry> entries = new ArrayList<>();
    private boolean failing;

    /**
     * Makes every write fail from now on.
     */
    public void failOnWrite() {
        failing = true;
    }

    @Override
    public synchronized void record(String subject, String actor, String action, String details) {
        if (failing) {
            throw new IllegalStateException("The audit log cannot write");
        }
        entries.add(new AuditEntry(entries.size() + 1L, subject, actor, action, details, Instant.now(), null, "test"));
    }

    @Override
    public synchronized List<AuditEntry> entriesOf(String subject) {
        return entries.stream().filter(entry -> entry.subject().equals(subject)).toList();
    }

    @Override
    public synchronized AuditChainCheck checkChain(String subject) {
        throw new UnsupportedOperationException("Not needed by the tests that use this double");
    }

    @Override
    public synchronized List<AgentCall> agentCalls(String actor, Instant from, Instant to, int limit) {
        throw new UnsupportedOperationException("Not needed by the tests that use this double");
    }
}
