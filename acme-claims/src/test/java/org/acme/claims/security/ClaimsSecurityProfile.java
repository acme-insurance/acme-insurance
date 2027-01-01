package org.acme.claims.security;

import java.util.Map;

import io.quarkus.test.junit.QuarkusTestProfile;

/**
 * Turns security on and adds a second customer, {@code paul}, whose customer id owns no policy.
 */
public class ClaimsSecurityProfile implements QuarkusTestProfile {

    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of(
                "acme.security.enabled", "true",
                "quarkus.security.users.embedded.users.paul",
                "b1edfe4013aab8a07c551816e02d686a65db56bda957f30f76b8b9c5313e3415d0bb84f2c4471c7c3ad57b441cca32fc54084ea127913876e4a0cff7d87c6f94",
                "quarkus.security.users.embedded.roles.paul", "customer",
                "acme.security.customers.paul", "C-2002");
    }
}
