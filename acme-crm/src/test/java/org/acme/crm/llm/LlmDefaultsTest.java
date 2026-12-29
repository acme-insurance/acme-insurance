package org.acme.crm.llm;

import java.time.Duration;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.llm.LlmConfig;
import org.acme.llm.LlmTimeoutCheck;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.eclipse.microprofile.config.Config;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The LLM settings an application does not set itself come from acme-middleware.
 */
@QuarkusTest
class LlmDefaultsTest {

    @Inject
    LlmConfig llmConfig;

    @Inject
    Config config;

    @Test
    void ac1TheTimeoutsHaveTheMiddlewareDefaults() {
        assertThat(llmConfig.timeout()).isEqualTo(Duration.ofSeconds(30));
        assertThat(llmConfig.callTimeout()).isEqualTo(60);
    }

    @Test
    void ac1TheTimeoutsReachTheClientAndFaultTolerance() {
        assertThat(config.getValue("quarkus.langchain4j.openai.timeout", Duration.class))
                .isEqualTo(Duration.ofSeconds(30));
        assertThat(config.getValue("quarkus.fault-tolerance.global.timeout.value", Integer.class)).isEqualTo(60);
    }

    @Test
    void ac1TheClaimApprovedLimitIsCheckedAndPassesWithTheDefaults() {
        assertThat(llmConfig.checkedChannels()).contains(java.util.List.of("claim-approved"));
        assertThatCode(() -> LlmTimeoutCheck.check(llmConfig, config)).doesNotThrowAnyException();
    }

    @Test
    void ac2ALimitNotAboveTheModelTimeoutsFailsAndNamesTheSettings() {
        Config low = new SmallRyeConfigBuilder().withDefaultValue(LIMIT, "90000").build();

        assertThatThrownBy(() -> LlmTimeoutCheck.check(llmConfig, low)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(LIMIT).hasMessageContaining("acme.llm.call-timeout")
                .hasMessageContaining("acme.llm.timeout");
    }

    @Test
    void ac3NoLimitFailsAndNamesTheLimitSettingToAdd() {
        Config none = new SmallRyeConfigBuilder().build();

        assertThatThrownBy(() -> LlmTimeoutCheck.check(llmConfig, none)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Set " + LIMIT);
    }

    private static final String LIMIT = "mp.messaging.incoming.claim-approved.throttled.unprocessed-record-max-age.ms";
}
