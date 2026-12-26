package org.acme.claims.policy;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/**
 * Configuration of the Policy read tables.
 */
@ConfigMapping(prefix = "acme.policy")
public interface PolicyConfig {

    /**
     * The topic that receives a Policy change event that cannot be read or applied. The channels of the Policy topics
     * read this value in {@code application.properties}.
     */
    @WithDefault("acme.policy.dead-letter")
    String deadLetterTopic();

    /**
     * The implementation behind {@link PolicyService}: {@code fake} or {@code view}.
     */
    @WithDefault("fake")
    PolicySource source();
}
