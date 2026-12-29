package org.acme.claims.payments;

import io.quarkus.runtime.configuration.DurationConverter;
import io.smallrye.config.SmallRyeConfig;
import io.smallrye.config.SmallRyeConfigBuilder;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.claims.messaging.ConsumerRetryConfig;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The limit of the {@code claim-approved-payments} channel is above the payment timeouts.
 */
@QuarkusTest
class PaymentsConsumerLimitCheckTest {

    @Inject
    PaymentsConsumerLimitCheck defaultCheck;

    @Test
    void ac1WithTheDefaultSettingsTheStartupCheckPasses() {
        assertThatCode(defaultCheck::verify).doesNotThrowAnyException();
    }

    @Test
    void ac2ALimitEqualToTheTimeoutsFailsAndNamesTheSettings() {
        long ms = Duration.ofMinutes(5).plusSeconds(10).toMillis();
        assertThatThrownBy(() -> check(Map.of(PaymentsConsumerLimitCheck.LIMIT_SETTING, String.valueOf(ms))).verify())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("unprocessed-record-max-age.ms")
                .hasMessageContaining("acme.claims.payments.settle-timeout")
                .hasMessageContaining("acme.claims.payments.listener-timeout");
    }

    @Test
    void ac2AMissingLimitUsesTheConnectorDefaultAndFails() {
        assertThatThrownBy(() -> check(Map.of()).verify()).isInstanceOf(IllegalStateException.class);
    }

    private static PaymentsConsumerLimitCheck check(Map<String, String> settings) {
        SmallRyeConfig config = new SmallRyeConfigBuilder()
                .withConverter(Duration.class, 100, new DurationConverter())
                .withMapping(PaymentWorkflowConfig.class)
                .withMapping(ConsumerRetryConfig.class)
                .withDefaultValues(settings)
                .build();
        return new PaymentsConsumerLimitCheck(config, config.getConfigMapping(PaymentWorkflowConfig.class),
                config.getConfigMapping(ConsumerRetryConfig.class));
    }
}
