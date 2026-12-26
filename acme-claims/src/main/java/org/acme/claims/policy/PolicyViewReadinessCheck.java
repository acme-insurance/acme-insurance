package org.acme.claims.policy;

import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.health.HealthCheck;
import org.eclipse.microprofile.health.HealthCheckResponse;
import org.eclipse.microprofile.health.HealthCheckResponseBuilder;
import org.eclipse.microprofile.health.Readiness;

/**
 * Keeps Claims not ready until each Policy read table holds a row (ADR 0013). On a first start the tables are empty
 * until Debezium has copied the Policy database, and a claim assessed before that fails with an unknown policy. The
 * rows stay after a restart, so Claims is ready again at once, even while Policy or Debezium is down. Always up in
 * {@code fake} mode.
 */
@Readiness
@ApplicationScoped
public class PolicyViewReadinessCheck implements HealthCheck {

    private static final String NAME = "Policy read tables";

    private final PolicyConfig config;
    private final PolicyFreshness freshness;

    public PolicyViewReadinessCheck(PolicyConfig config, PolicyFreshness freshness) {
        this.config = config;
        this.freshness = freshness;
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
        return response.build();
    }
}
