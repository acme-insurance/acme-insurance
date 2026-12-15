package org.acme.crm.policy;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/**
 * Configuration of the fake policy administration system.
 */
@ConfigMapping(prefix = "acme.crm.policy.fake")
public interface PolicyFakeConfig {

    /**
     * Classpath location of the policies JSON file.
     */
    @WithDefault("sample/policies.json")
    String policiesResource();
}
