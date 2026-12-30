package org.acme.claims.policy;

import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.health.HealthCheck;
import org.eclipse.microprofile.health.HealthCheckResponse;
import org.eclipse.microprofile.health.HealthCheckResponseBuilder;
import org.eclipse.microprofile.health.Readiness;

/**
 * Keeps Claims not ready until each Policy read table holds a row and the consumers hold every partition of the Policy
 * topics (ADR 0013). On a first start the tables are empty until Debezium has copied the Policy database, and a claim
 * assessed before that fails with an unknown policy. After a restart the rows stay, but the group can take about 35
 * seconds to give the partitions back, and a claim assessed meanwhile uses old facts. Policy or Debezium being down
 * does not make Claims not ready once the partitions are assigned. Always up in
 * {@code fake} mode.
 */
@Readiness
@ApplicationScoped
public class PolicyViewReadinessCheck implements HealthCheck {

    private static final String NAME = "Policy read tables";

    private final PolicyConfig config;
    private final PolicyFreshness freshness;
    private final PolicyPartitionAssignments assignments;

    public PolicyViewReadinessCheck(PolicyConfig config, PolicyFreshness freshness,
            PolicyPartitionAssignments assignments) {
        this.config = config;
        this.freshness = freshness;
        this.assignments = assignments;
    }

    @Override
    public HealthCheckResponse call() {
        if (config.source() != PolicySource.VIEW) {
            return HealthCheckResponse.up(NAME);
        }
        HealthCheckResponseBuilder response = HealthCheckResponse.named(NAME).up();
        for (TableFreshness table : freshness.tables()) {
            boolean filled = table.lastChangeAt() != null;
            response.withData(table.table(), filled ? "filled" : "empty");
            if (!filled) {
                response.down();
            }
        }
        for (String topic : assignments.topics()) {
            boolean assigned = assignments.isAssigned(topic);
            response.withData(topic, assigned ? "assigned" : "waiting for partitions");
            if (!assigned) {
                response.down();
            }
        }
        return response.build();
    }
}
