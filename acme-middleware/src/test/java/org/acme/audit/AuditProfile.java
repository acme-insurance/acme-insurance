package org.acme.audit;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Set;

/**
 * Replaces the audit log by a test double that can fail on write.
 */
public class AuditProfile implements QuarkusTestProfile {

    @Override
    public Set<Class<?>> getEnabledAlternatives() {
        return Set.of(FailingAuditLog.class);
    }
}
