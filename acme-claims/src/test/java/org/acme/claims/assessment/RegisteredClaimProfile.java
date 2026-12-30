package org.acme.claims.assessment;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The assessment doubles, plus an assessor whose start can fail on demand and a usage report whose read can fail on demand. The scheduler is off, so only the test runs the job. The recovery batch holds two claims and at most two assessments run at the same time, so the batch and limit tests share this profile.
 */
public class RegisteredClaimProfile extends AssessmentProfile {

    @Override
    public Set<Class<?>> getEnabledAlternatives() {
        Set<Class<?>> alternatives = new HashSet<>(super.getEnabledAlternatives());
        alternatives.add(FailingStartAssessor.class);
        alternatives.add(FailingUsageReport.class);
        return alternatives;
    }

    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of("quarkus.scheduler.enabled", "false", "acme.claims.recovery-batch-size", "2",
                "acme.claims.max-parallel-assessments", "2");
    }
}
