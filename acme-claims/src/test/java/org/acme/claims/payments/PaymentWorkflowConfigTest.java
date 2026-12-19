package org.acme.claims.payments;

import io.quarkus.runtime.configuration.DurationConverter;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The settle timeout has a documented default.
 */
@QuarkusTest
class PaymentWorkflowConfigTest {

    @Inject
    PaymentWorkflowConfig config;

    @Test
    void ac2WithoutAConfiguredValueTheSettleTimeoutIsFiveMinutes() {
        assertThat(config.settleTimeout()).isEqualTo(Duration.ofMinutes(5));
    }

    @Test
    void ac2WithoutAConfiguredValueTheListenerTimeoutIsTenSecondsAndTheProbeIntervalFiveMilliseconds() {
        PaymentWorkflowConfig defaults = new SmallRyeConfigBuilder()
                .withConverter(Duration.class, 100, new DurationConverter())
                .withMapping(PaymentWorkflowConfig.class)
                .build().getConfigMapping(PaymentWorkflowConfig.class);

        assertThat(defaults.listenerTimeout()).isEqualTo(Duration.ofSeconds(10));
        assertThat(defaults.probeInterval()).isEqualTo(Duration.ofMillis(5));
    }

    @Test
    void ac1ApplicationPropertiesDoesNotSetTheSettleTimeout() throws IOException {
        Path file = Path.of("src/main/resources/application.properties");
        assertThat(file).exists();
        assertThat(Files.readAllLines(file))
                .map(String::strip)
                .noneMatch(line -> line.startsWith("acme.claims.payments.settle-timeout"));
    }
}
