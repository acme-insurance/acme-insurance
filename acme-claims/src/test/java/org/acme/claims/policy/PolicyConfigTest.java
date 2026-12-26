package org.acme.claims.policy;

import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The defaults of {@link PolicyConfig}.
 */
class PolicyConfigTest {

    @Test
    void ac3TheSourceDefaultsToTheFake() {
        PolicyConfig config = new SmallRyeConfigBuilder().withMapping(PolicyConfig.class)
                .withDefaultValue("acme.policy.dead-letter-topic", "dlt").build()
                .getConfigMapping(PolicyConfig.class);

        assertThat(config.source()).isEqualTo(PolicySource.FAKE);
    }

    @Test
    void theSourceViewSelectsTheView() {
        PolicyConfig config = new SmallRyeConfigBuilder().withMapping(PolicyConfig.class)
                .withDefaultValue("acme.policy.dead-letter-topic", "dlt")
                .withDefaultValue("acme.policy.source", "view").build().getConfigMapping(PolicyConfig.class);

        assertThat(config.source()).isEqualTo(PolicySource.VIEW);
    }
}
