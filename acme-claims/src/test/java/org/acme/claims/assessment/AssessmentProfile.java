package org.acme.claims.assessment;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Set;

/**
 * Replaces the two agents and the documents service of the assessment by test doubles, so no test reaches a model.
 */
public class AssessmentProfile implements QuarkusTestProfile {

    @Override
    public Set<Class<?>> getEnabledAlternatives() {
        return Set.of(StubEstimateExtractor.class, StubDamageAssessor.class, StubDocumentService.class);
    }
}
