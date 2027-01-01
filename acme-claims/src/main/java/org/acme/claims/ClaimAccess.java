package org.acme.claims;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;

/**
 * Tells which claims the caller may see.
 */
@ApplicationScoped
public class ClaimAccess {

    private final ClaimAccessConfig config;

    ClaimAccess(ClaimAccessConfig config) {
        this.config = config;
    }

    /**
     * The policies whose claims the caller is limited to.
     *
     * @return the policy numbers, or empty when the caller is not limited to its own claims
     */
    public java.util.Optional<List<String>> ownPolicies() {
        throw new UnsupportedOperationException();
    }
}
