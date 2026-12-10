package org.acme.claims.assessment;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Set;

/**
 * Replaces the four agents, the documents service and the policy service of the assessment by test doubles, so no test reaches a model.
 */
public class AssessmentProfile implements QuarkusTestProfile {

    @Override
    public Set<Class<?>> getEnabledAlternatives() {
        return Set.of(StubEstimateExtractor.class, StubDamageAssessor.class, StubFraudScorer.class,
                StubCustomerViewAgent.class, StubDocumentService.class, StubPolicyService.class);
    }
}
