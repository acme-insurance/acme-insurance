package org.acme.agentusage;

import jakarta.enterprise.context.ApplicationScoped;

import java.time.Instant;
import java.util.List;

/**
 * Agent usage report computed by the database from the audit log table.
 */
@ApplicationScoped
public class PersistentAgentUsageReport implements AgentUsageReport {

    @Override
    public List<AgentUsage> between(Instant from, Instant to) {
        throw new UnsupportedOperationException();
    }
}
