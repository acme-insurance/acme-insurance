package org.acme.claims.policy;

import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The default of {@link PolicyConfig}.
 */
class PolicyConfigTest {

    @Test
    void theDeadLetterTopicDefaultsToAcmePolicyDeadLetter() {
        PolicyConfig config = new SmallRyeConfigBuilder().withMapping(PolicyConfig.class).build()
                .getConfigMapping(PolicyConfig.class);

        assertThat(config.deadLetterTopic()).isEqualTo("acme.policy.dead-letter");
    }
}
