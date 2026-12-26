package org.acme.claims.policy;

import jakarta.enterprise.context.Dependent;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.Produces;

/**
 * Picks the {@link PolicyService} implementation named by {@code acme.policy.source}.
 */
@Dependent
public class PolicyServiceSelector {

    /**
     * Gives the fake or the view, as configured.
     *
     * @param config the Policy configuration
     * @param fake   the fake, created only when selected
     * @param view   the view, created only when selected
     * @return the selected implementation
     */
    @Produces
    @Dependent
    PolicyService policyService(PolicyConfig config, Instance<FakePolicyService> fake,
            Instance<ViewPolicyService> view) {
        return switch (config.source()) {
            case FAKE -> fake.get();
            case VIEW -> view.get();
        };
    }
}
