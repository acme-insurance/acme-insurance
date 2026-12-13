package org.acme.claims.assessment;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The assessment doubles, plus a clock that can fail on demand. The scheduler is off, so only the test runs the job.
 */
public class RegisteredClaimProfile extends AssessmentProfile {

    @Override
    public Set<Class<?>> getEnabledAlternatives() {
        Set<Class<?>> alternatives = new HashSet<>(super.getEnabledAlternatives());
        alternatives.add(FlakyClock.class);
        return alternatives;
    }

    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of("quarkus.scheduler.enabled", "false");
    }
}
