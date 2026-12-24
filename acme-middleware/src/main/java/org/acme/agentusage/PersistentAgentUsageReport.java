package org.acme.agentusage;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Agent usage report computed by the database from the audit log table. The token fields are read from the
 * {@code tokenUsage} object of the entry details, in the form of {@code TokenUsageDetails}. An entry whose details are not valid JSON counts as a
 * call without usage.
 */
@ApplicationScoped
public class PersistentAgentUsageReport implements AgentUsageReport {

    private static final String ACTION = "agent-call";

    private static final String QUERY = """
            select actor,
                   count(*),
                   coalesce(sum((usage ->> 'inputTokens')::bigint), 0),
                   coalesce(sum((usage ->> 'outputTokens')::bigint), 0),
                   count(*) filter (where (usage ->> 'inputTokens') is null
                                      and (usage ->> 'outputTokens') is null)
            from (select actor,
                         case when details is json then (details::jsonb -> 'tokenUsage') end as usage
                  from audit_log
                  where action = :action and recordedAt >= :from and recordedAt < :to) entries
            group by actor
            order by actor
            """;

    private static final String SUBJECT_QUERY = """
            select coalesce(sum(coalesce((usage ->> 'inputTokens')::bigint, 0)
                              + coalesce((usage ->> 'outputTokens')::bigint, 0)), 0)
            from (select case when details is json then (details::jsonb -> 'tokenUsage') end as usage
                  from audit_log
                  where action = :action and subject = :subject) entries
            """;

    private final EntityManager entityManager;

    /**
     * Creates the report.
     *
     * @param entityManager reads the audit log table
     */
    public PersistentAgentUsageReport(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    @Transactional
    @SuppressWarnings("unchecked")
    public List<AgentUsage> between(Instant from, Instant to) {
        List<Object[]> rows = entityManager.createNativeQuery(QUERY)
                .setParameter("action", ACTION)
                .setParameter("from", from)
                .setParameter("to", to)
                .getResultList();
        return rows.stream()
                .map(row -> new AgentUsage((String) row[0], ((Number) row[1]).longValue(),
                        ((Number) row[2]).longValue(), ((Number) row[3]).longValue(), ((Number) row[4]).longValue()))
                .toList();
    }

    @Override
    @Transactional
    public long tokensOf(String subject) {
        return ((Number) entityManager.createNativeQuery(SUBJECT_QUERY)
                .setParameter("action", ACTION)
                .setParameter("subject", subject)
                .getSingleResult()).longValue();
    }
}
