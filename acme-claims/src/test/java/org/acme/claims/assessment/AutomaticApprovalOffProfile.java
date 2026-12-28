package org.acme.claims.assessment;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Map;
import java.util.Set;

/**
 * Like {@link AssessmentProfile}, but with {@code acme.claims.routing.automatic-approval=false}.
 */
public class AutomaticApprovalOffProfile implements QuarkusTestProfile {

    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of("acme.claims.routing.automatic-approval", "false");
    }

    @Override
    public Set<Class<?>> getEnabledAlternatives() {
        return Set.of(StubEstimateExtractor.class, StubDamageAssessor.class, StubFraudScorer.class,
                StubCustomerViewer.class, StubDocumentService.class, StubPolicyService.class);
    }
}
