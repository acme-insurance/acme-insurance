package org.acme.llm;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

class LlmModelCheckTest {

    private static LlmConfig withModels(Map<String, String> models) {
        return new TestLlmConfig(Duration.ofSeconds(30), 60, "m", Map.of(), java.util.Optional.empty(), models);
    }

    @Test
    void ac4ASettingForAnAgentThatDoesNotExistFailsAndNamesTheSetting() {
        LlmConfig config = withModels(Map.of("FraudAgnt", "gpt-4o"));

        assertThatThrownBy(() -> LlmModelCheck.check(config, Set.of("FraudAgent", "DamageAgent")))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("acme.llm.models.FraudAgnt");
    }

    @Test
    void ac4SettingsForExistingAgentsPass() {
        LlmConfig config = withModels(Map.of("FraudAgent", "gpt-4o"));

        assertThatCode(() -> LlmModelCheck.check(config, Set.of("FraudAgent", "DamageAgent")))
                .doesNotThrowAnyException();
    }

    @Test
    void ac4NoSettingPasses() {
        assertThatCode(() -> LlmModelCheck.check(withModels(Map.of()), Set.of())).doesNotThrowAnyException();
    }
}
