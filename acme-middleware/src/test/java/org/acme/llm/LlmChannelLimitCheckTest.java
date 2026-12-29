package org.acme.llm;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.eclipse.microprofile.config.Config;
import org.junit.jupiter.api.Test;

import io.quarkus.runtime.StartupEvent;
import io.smallrye.config.SmallRyeConfigBuilder;

/**
 * Unit test of the channel limit check: no application is needed.
 */
class LlmChannelLimitCheckTest {

    private static final String LIMIT = "mp.messaging.incoming.claim-approved.throttled.unprocessed-record-max-age.ms";

    private static Config config(Map<String, String> properties) {
        return new SmallRyeConfigBuilder().withDefaultValues(properties).build();
    }

    private static LlmConfig llm(int timeoutSeconds, int callTimeoutSeconds, String... channels) {
        return new TestLlmConfig(Duration.ofSeconds(timeoutSeconds), callTimeoutSeconds, "m", Map.of(),
                Optional.of(List.of(channels)));
    }

    @Test
    void ac1ALimitAboveTheCallTimeoutPlusTheModelTimeoutPasses() {
        assertThatCode(() -> LlmTimeoutCheck.check(llm(30, 60, "claim-approved"), config(Map.of(LIMIT, "180000"))))
                .doesNotThrowAnyException();
    }

    @Test
    void ac1NoCheckedChannelPassesWhateverTheTimeouts() {
        assertThatCode(() -> LlmTimeoutCheck.check(llm(30, 60), config(Map.of()))).doesNotThrowAnyException();
    }

    @Test
    void ac2ALimitEqualToTheSumFailsAndNamesTheSettings() {
        assertThatThrownBy(() -> LlmTimeoutCheck.check(llm(30, 60, "claim-approved"),
                config(Map.of(LIMIT, "90000")))).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(LIMIT).hasMessageContaining("acme.llm.call-timeout")
                .hasMessageContaining("acme.llm.timeout");
    }

    @Test
    void ac2ALimitOneMillisecondAboveTheSumPasses() {
        assertThatCode(() -> LlmTimeoutCheck.check(llm(30, 60, "claim-approved"), config(Map.of(LIMIT, "90001"))))
                .doesNotThrowAnyException();
    }

    @Test
    void ac4AChannelWithoutLimitFailsWhenTheSumIs60SecondsOrMoreAndNamesTheSettingToAdd() {
        assertThatThrownBy(() -> LlmTimeoutCheck.check(llm(30, 30, "claim-approved"), config(Map.of())))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining(LIMIT);
    }

    @Test
    void ac4AChannelWithoutLimitPassesWhenTheSumIsBelow60Seconds() {
        assertThatCode(() -> LlmTimeoutCheck.check(llm(10, 20, "claim-approved"), config(Map.of())))
                .doesNotThrowAnyException();
    }

    @Test
    void ac2EveryCheckedChannelIsChecked() {
        String other = "mp.messaging.incoming.other.throttled.unprocessed-record-max-age.ms";
        assertThatThrownBy(() -> LlmTimeoutCheck.check(llm(30, 60, "claim-approved", "other"),
                config(Map.of(LIMIT, "180000", other, "1000")))).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(other);
    }

    @Test
    void ac2StartupFailsWhenACheckedChannelLimitIsTooLow() {
        LlmTimeoutCheck check = new LlmTimeoutCheck(llm(30, 60, "claim-approved"), config(Map.of(LIMIT, "90000")));
        assertThatThrownBy(() -> check.onStart(new StartupEvent())).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(LIMIT);
    }

    @Test
    void ac4StartupFailsWhenACheckedChannelHasNoLimitAndTheSumIs60SecondsOrMore() {
        LlmTimeoutCheck check = new LlmTimeoutCheck(llm(30, 60, "claim-approved"), config(Map.of()));
        assertThatThrownBy(() -> check.onStart(new StartupEvent())).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(LIMIT);
    }
}
