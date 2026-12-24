package org.acme.agentusage;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.audit.AuditEntryEntity;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class AgentUsageReportTest {

    private static final Instant BASE = Instant.parse("2030-01-01T00:00:00Z");

    @Inject
    AgentUsageReport report;

    /**
     * Gives each test its own window far in the future, so tests do not see each other's rows.
     */
    private static Instant windowStart() {
        return BASE.plusSeconds(Math.abs(UUID.randomUUID().getMostSignificantBits() % 1_000_000) * 100);
    }

    private static void insert(String actor, String action, String details, Instant at) {
        insert("subject-" + UUID.randomUUID(), actor, action, details, at);
    }

    private static void insert(String subject, String actor, String action, String details, Instant at) {
        QuarkusTransaction.requiringNew().run(() -> {
            AuditEntryEntity row = new AuditEntryEntity();
            row.subject = subject;
            row.actor = actor;
            row.action = action;
            row.details = details;
            row.recordedAt = at;
            row.persist();
        });
    }

    private static String usage(int input, int output) {
        return usage("m", input, output);
    }

    private static String usage(String model, int input, int output) {
        return "{\"model\":\"" + model + "\",\"tokenUsage\":{\"inputTokens\":" + input + ",\"outputTokens\":" + output + "}}";
    }

    @Test
    void totalsPerActorSortedByName() {
        Instant from = windowStart();
        Instant to = from.plusSeconds(60);
        insert("FraudAgent", "agent-call", usage(100, 10), from.plusSeconds(1));
        insert("FraudAgent", "agent-call", usage(50, 5), from.plusSeconds(2));
        insert("DamageAgent", "agent-call", usage(7, 3), from.plusSeconds(3));

        assertThat(report.between(from, to)).containsExactly(
                new AgentUsage("DamageAgent", "m", 1, 7, 3, 0),
                new AgentUsage("FraudAgent", "m", 2, 150, 15, 0));
    }

    @Test
    void ac2OneAgentOnTwoModelsGivesOneRowPerModel() {
        Instant from = windowStart();
        insert("FraudAgent", "agent-call", usage("big", 100, 10), from.plusSeconds(1));
        insert("FraudAgent", "agent-call", usage("small", 7, 3), from.plusSeconds(2));
        insert("FraudAgent", "agent-call", usage("small", 1, 1), from.plusSeconds(3));

        assertThat(report.between(from, from.plusSeconds(60))).containsExactly(
                new AgentUsage("FraudAgent", "big", 1, 100, 10, 0),
                new AgentUsage("FraudAgent", "small", 2, 8, 4, 0));
    }

    @Test
    void entriesOutsideTheWindowOrWithAnotherActionAreNotCounted() {
        Instant from = windowStart();
        Instant to = from.plusSeconds(60);
        insert("FraudAgent", "agent-call", usage(100, 10), from);
        insert("FraudAgent", "agent-call", usage(1, 1), from.minusSeconds(1));
        insert("FraudAgent", "agent-call", usage(1, 1), to);
        insert("FraudAgent", "decision", usage(1, 1), from.plusSeconds(5));

        assertThat(report.between(from, to)).containsExactly(new AgentUsage("FraudAgent", "m", 1, 100, 10, 0));
    }

    @Test
    void anEntryWithoutTokenUsageIsACallWithoutUsage() {
        Instant from = windowStart();
        Instant to = from.plusSeconds(60);
        insert("FraudAgent", "agent-call", "{\"model\":\"m\"}", from.plusSeconds(1));
        insert("FraudAgent", "agent-call", "{\"model\":\"m\",\"tokenUsage\":null}", from.plusSeconds(2));
        insert("FraudAgent", "agent-call", usage(20, 4), from.plusSeconds(3));

        assertThat(report.between(from, to)).containsExactly(new AgentUsage("FraudAgent", "m", 3, 20, 4, 2));
    }

    @Test
    void anEntryWithInvalidJsonDoesNotFailTheReportAndOtherEntriesAreCounted() {
        Instant from = windowStart();
        Instant to = from.plusSeconds(60);
        insert("FraudAgent", "agent-call", "not json at all", from.plusSeconds(1));
        insert("FraudAgent", "agent-call", usage(20, 4), from.plusSeconds(2));

        assertThat(report.between(from, to)).containsExactly(
                new AgentUsage("FraudAgent", "m", 1, 20, 4, 0),
                new AgentUsage("FraudAgent", null, 1, 0, 0, 1));
    }

    @Test
    void anEntryWithInvalidJsonIsACallWithoutUsage() {
        Instant from = windowStart();
        Instant to = from.plusSeconds(60);
        insert("FraudAgent", "agent-call", "{\"tokenUsage\": ", from.plusSeconds(1));

        assertThat(report.between(from, to)).containsExactly(new AgentUsage("FraudAgent", null, 1, 0, 0, 1));
    }

    @Test
    void aWindowWithoutEntriesGivesAnEmptyList() {
        Instant from = windowStart();

        assertThat(report.between(from, from.plusSeconds(60))).isEqualTo(List.of());
    }

    @Test
    void ac4TokensOfASubjectSumOnlyItsAgentCallsAndEntriesWithoutUsageCountAsZero() {
        String subject = "claim-" + UUID.randomUUID();
        Instant at = windowStart();
        insert(subject, "FraudAgent", "agent-call", usage(100, 10), at);
        insert(subject, "DamageAgent", "agent-call", usage(7, 3), at);
        insert(subject, "DamageAgent", "agent-call", "{\"model\":\"m\",\"tokenUsage\":null}", at);
        insert(subject, "ClaimRouter", "routing", usage(1000, 1000), at);
        insert("claim-" + UUID.randomUUID(), "FraudAgent", "agent-call", usage(500, 500), at);

        assertThat(report.tokensOf(subject)).isEqualTo(120);
        assertThat(report.tokensOf("claim-" + UUID.randomUUID())).isZero();
    }
}
