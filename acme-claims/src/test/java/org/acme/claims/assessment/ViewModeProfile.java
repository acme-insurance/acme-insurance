package org.acme.claims.assessment;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Map;
import java.util.Set;

/**
 * Like {@link AssessmentProfile}, but the policy service is the real one reading the read tables
 * ({@code acme.policy.source=view}). The agents and the documents service stay test doubles.
 */
public class ViewModeProfile implements QuarkusTestProfile {

    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of("acme.policy.source", "view");
    }

    @Override
    public Set<Class<?>> getEnabledAlternatives() {
        return Set.of(StubEstimateExtractor.class, StubDamageAssessor.class, StubFraudScorer.class,
                StubCustomerViewer.class, StubDocumentService.class);
    }
}
