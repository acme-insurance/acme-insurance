package org.acme.claims;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The decision channels choose their acknowledgment and failure strategy explicitly.
 */
@QuarkusTest
class DecisionChannelConfigTest {

    @ParameterizedTest
    @ValueSource(strings = {"claim-approved", "claim-rejected"})
    void theProducerWaitsForAllReplicasAndIsIdempotent(String channel) {
        var config = ConfigProvider.getConfig();
        String prefix = "mp.messaging.outgoing." + channel + ".";

        assertThat(config.getValue(prefix + "acks", String.class)).isEqualTo("all");
        assertThat(config.getValue(prefix + "enable.idempotence", String.class)).isEqualTo("true");
    }
}
