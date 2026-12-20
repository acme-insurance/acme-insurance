package org.acme.claims.assessment;

import java.util.HashMap;
import java.util.Map;

/**
 * The recovery profile with at most two assessments at the same time.
 */
public class ParallelLimitProfile extends RegisteredClaimProfile {

    @Override
    public Map<String, String> getConfigOverrides() {
        Map<String, String> overrides = new HashMap<>(super.getConfigOverrides());
        overrides.put("acme.claims.max-parallel-assessments", "2");
        return overrides;
    }
}
