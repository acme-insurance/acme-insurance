package org.acme.claims.policy;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/**
 * Configuration of the fake Policy service.
 */
@ConfigMapping(prefix = "acme.policy.fake")
public interface PolicyFakeConfig {

    /**
     * Classpath location of the customers JSON file.
     */
    @WithDefault("sample/customers.json")
    String customersResource();

    /**
     * Classpath location of the policies JSON file.
     */
    @WithDefault("sample/policies.json")
    String policiesResource();
}
