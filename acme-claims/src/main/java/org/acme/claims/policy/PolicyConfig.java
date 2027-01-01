package org.acme.claims.policy;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/**
 * Configuration of the Policy read tables.
 */
@ConfigMapping(prefix = "acme.policy")
public interface PolicyConfig {

    /**
     * The topic that receives a Policy change event that cannot be read or applied. It has no default here: the channels
     * of the Policy topics read the value set in {@code application.properties}.
     */
    String deadLetterTopic();

    /**
     * The topic of the customer facts. The channel {@code policy-customers} reads the value set here.
     */
    String customersTopic();

    /**
     * The topic of the policy facts. The channel {@code policy-policies} reads the value set here.
     */
    String policiesTopic();

    /**
     * The topic of the coverage facts. The channel {@code policy-coverages} reads the value set here.
     */
    String coveragesTopic();

    /**
     * The implementation behind {@link PolicyService}: {@code fake} or {@code view}.
     */
    @WithDefault("fake")
    PolicySource source();
}
