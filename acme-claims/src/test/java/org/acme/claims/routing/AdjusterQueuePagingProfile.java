package org.acme.claims.routing;

import org.acme.claims.assessment.AssessmentProfile;

import java.util.Map;

/**
 * The assessment doubles, with a page size of two claims.
 */
public class AdjusterQueuePagingProfile extends AssessmentProfile {

    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of("acme.claims.adjuster-page-size", "2");
    }
}
