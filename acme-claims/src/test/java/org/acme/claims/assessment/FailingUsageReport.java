package org.acme.claims.assessment;

import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Singleton;
import org.acme.agentusage.AgentUsage;
import org.acme.agentusage.AgentUsageReport;
import org.acme.agentusage.PersistentAgentUsageReport;

import java.time.Instant;
import java.util.List;

/**
 * Test double for the usage report: the real report, except that the read of the tokens of a subject can be made to
 * throw. It is a singleton so that the test and the assessor see the same instance.
 */
@Alternative
@Singleton
public class FailingUsageReport implements AgentUsageReport {

    /**
     * What the failing read throws. The message holds a fake personal value, to check that logs never copy it.
     */
    public static class ReadFailure extends RuntimeException {
        public ReadFailure() {
            super("Marie Dupont, 12 rue des Lilas");
        }
    }

    private final PersistentAgentUsageReport delegate;
    private volatile RuntimeException failure;

    public FailingUsageReport(PersistentAgentUsageReport delegate) {
        this.delegate = delegate;
    }

    /**
     * Makes every read of the tokens of a subject throw this exception.
     *
     * @param error the exception to throw
     */
    public void failWith(RuntimeException error) {
        failure = error;
    }

    /**
     * Makes the reads go through the real report again.
     */
    public void reset() {
        failure = null;
    }

    @Override
    public List<AgentUsage> between(Instant from, Instant to) {
        return delegate.between(from, to);
    }

    @Override
    public long tokensOf(String subject) {
        RuntimeException error = failure;
        if (error != null) {
            throw error;
        }
        return delegate.tokensOf(subject);
    }
}
