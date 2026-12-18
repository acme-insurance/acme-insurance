package org.acme.claims;

import org.acme.claims.assessment.AssessmentProfile;

import java.util.HashMap;
import java.util.Map;

/**
 * Uses the stub agents and pages of two claims, for the claim list and the adjuster queue. Shared by the paging tests:
 * each distinct profile restarts the application.
 */
public class PageOfTwoProfile extends AssessmentProfile {

    @Override
    public Map<String, String> getConfigOverrides() {
        Map<String, String> overrides = new HashMap<>(super.getConfigOverrides());
        overrides.put("acme.claims.list-page-size", "2");
        overrides.put("acme.claims.adjuster-page-size", "2");
        return overrides;
    }
}
