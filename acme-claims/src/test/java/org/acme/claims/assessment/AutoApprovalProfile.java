package org.acme.claims.assessment;

import io.quarkus.test.junit.QuarkusTestProfile;
import org.acme.claims.FailingOutbox;

import java.util.HashSet;
import java.util.Set;

/**
 * The assessment test doubles, plus an outbox that can fail on write.
 */
public class AutoApprovalProfile implements QuarkusTestProfile {

    @Override
    public Set<Class<?>> getEnabledAlternatives() {
        Set<Class<?>> alternatives = new HashSet<>(new AssessmentProfile().getEnabledAlternatives());
        alternatives.add(FailingOutbox.class);
        return alternatives;
    }
}
