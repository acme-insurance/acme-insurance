package org.acme.audit;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

import java.util.List;

/**
 * Test double for the audit log: it stores entries like the real one, or fails on write when told to.
 */
@Alternative
@ApplicationScoped
public class FailingAuditLog implements AuditLog {

    private final PersistentAuditLog delegate;
    private volatile boolean failing;
    private volatile String failingActor;

    public FailingAuditLog(PersistentAuditLog delegate) {
        this.delegate = delegate;
    }

    /**
     * Makes every write fail from now on.
     */
    public void failOnWrite() {
        failing = true;
    }

    /**
     * Makes the writes of one actor fail from now on, the writes of the others still work.
     *
     * @param actor the actor whose entries cannot be written
     */
    public void failOnWrite(String actor) {
        failingActor = actor;
    }

    /**
     * Makes writes work again.
     */
    public void reset() {
        failing = false;
        failingActor = null;
    }

    @Override
    public void record(String subject, String actor, String action, String details) {
        if (failing || actor.equals(failingActor)) {
            throw new IllegalStateException("The audit log cannot write");
        }
        delegate.record(subject, actor, action, details);
    }

    @Override
    public List<AuditEntry> entriesOf(String subject) {
        return delegate.entriesOf(subject);
    }

    @Override
    public AuditChainCheck checkChain(String subject) {
        return delegate.checkChain(subject);
    }

    @Override
    public List<AgentCall> agentCalls(String actor, java.time.Instant from, java.time.Instant to, int limit) {
        return delegate.agentCalls(actor, from, to, limit);
    }
}
