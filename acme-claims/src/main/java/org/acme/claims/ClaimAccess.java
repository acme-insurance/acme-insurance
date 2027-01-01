package org.acme.claims;

import java.util.List;
import java.util.Optional;

import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.ApplicationScoped;
import org.acme.claims.policy.Policy;
import org.acme.claims.policy.PolicyService;
import org.acme.identity.IdentityConfig;

/**
 * Tells which claims the caller may see. A customer sees the claims on the policies of their customer id. An adjuster
 * and a regulator see every claim. With security off, everybody does.
 */
@ApplicationScoped
public class ClaimAccess {

    private static final String CUSTOMER = "customer";

    private final IdentityConfig security;
    private final ClaimAccessConfig config;
    private final SecurityIdentity identity;
    private final PolicyService policies;

    ClaimAccess(IdentityConfig security, ClaimAccessConfig config, SecurityIdentity identity, PolicyService policies) {
        this.security = security;
        this.config = config;
        this.identity = identity;
        this.policies = policies;
    }

    /**
     * The policies whose claims the caller is limited to.
     *
     * @return the policy numbers, empty list when the customer has none, or empty when the caller is not limited to
     *         its own claims
     */
    public Optional<List<String>> ownPolicies() {
        if (!security.enabled() || identity.isAnonymous() || !identity.hasRole(CUSTOMER)
                || identity.hasRole("adjuster") || identity.hasRole("regulator")) {
            return Optional.empty();
        }
        String customerId = config.customers().get(identity.getPrincipal().getName());
        if (customerId == null) {
            return Optional.of(List.of());
        }
        return Optional.of(policies.policiesOf(customerId).stream().map(Policy::number).toList());
    }

    /**
     * Tells whether the caller may see the claims of a policy.
     *
     * @param policyNumber the policy number
     * @return true when the caller is not limited, or the policy is one of theirs
     */
    public boolean canSee(String policyNumber) {
        return ownPolicies().map(own -> own.contains(policyNumber)).orElse(true);
    }
}
