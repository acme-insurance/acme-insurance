package org.acme.claims.policy;

import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The defaults of {@link PolicyConfig}.
 */
class PolicyConfigTest {

    @Test
    void ac3TheSourceDefaultsToTheFake() {
        PolicyConfig config = new SmallRyeConfigBuilder().withMapping(PolicyConfig.class)
                .withDefaultValue("acme.policy.dead-letter-topic", "dlt")
                .withDefaultValue("acme.policy.customers-topic", "c").withDefaultValue("acme.policy.policies-topic", "p")
                .withDefaultValue("acme.policy.coverages-topic", "v").build()
                .getConfigMapping(PolicyConfig.class);

        assertThat(config.source()).isEqualTo(PolicySource.FAKE);
    }

    @Test
    void ac2AMissingTopicNameFailsWithTheKey() {
        SmallRyeConfigBuilder builder = new SmallRyeConfigBuilder().withMapping(PolicyConfig.class)
                .withDefaultValue("acme.policy.dead-letter-topic", "dlt")
                .withDefaultValue("acme.policy.customers-topic", "c")
                .withDefaultValue("acme.policy.coverages-topic", "v");

        assertThatThrownBy(builder::build).hasMessageContaining("acme.policy.policies-topic");
    }

    @Test
    void theSourceViewSelectsTheView() {
        PolicyConfig config = new SmallRyeConfigBuilder().withMapping(PolicyConfig.class)
                .withDefaultValue("acme.policy.dead-letter-topic", "dlt")
                .withDefaultValue("acme.policy.customers-topic", "c").withDefaultValue("acme.policy.policies-topic", "p")
                .withDefaultValue("acme.policy.coverages-topic", "v")
                .withDefaultValue("acme.policy.source", "view").build().getConfigMapping(PolicyConfig.class);

        assertThat(config.source()).isEqualTo(PolicySource.VIEW);
    }
}
