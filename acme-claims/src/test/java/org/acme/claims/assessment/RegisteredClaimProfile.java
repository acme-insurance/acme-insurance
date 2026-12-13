package org.acme.claims.assessment;

import java.util.HashSet;
import java.util.Set;

/**
 * The assessment doubles, plus a clock that can fail on demand.
 */
public class RegisteredClaimProfile extends AssessmentProfile {

    @Override
    public Set<Class<?>> getEnabledAlternatives() {
        Set<Class<?>> alternatives = new HashSet<>(super.getEnabledAlternatives());
        alternatives.add(FlakyClock.class);
        return alternatives;
    }
}
