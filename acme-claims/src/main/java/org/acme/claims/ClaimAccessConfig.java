package org.acme.claims;

import java.util.Map;

import io.smallrye.config.ConfigMapping;

/**
 * Links the users of the embedded realm to customer ids.
 */
@ConfigMapping(prefix = "acme.security")
public interface ClaimAccessConfig {

    /**
     * The customer id of each customer user, by user name, for example {@code acme.security.customers.marie=C-1001}.
     *
     * @return the customer ids by user name, empty when no user is linked
     */
    Map<String, String> customers();
}
