package org.acme.claims.llm;

import org.acme.llm.StubChatModel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import dev.langchain4j.model.chat.ChatModel;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.llm.LlmConfig;
import org.eclipse.microprofile.config.Config;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class LlmWiringTest {

    @Inject
    Config config;

    @Inject
    LlmConfig llmConfig;

    @Inject
    ChatModel chatModel;

    @Test
    void openAiKeyComesOnlyFromTheEnvironmentVariable() {
        String raw = config.getConfigValue("quarkus.langchain4j.openai.api-key").getRawValue();

        assertThat(raw).contains("${OPENAI_API_KEY");
    }

    @Test
    void noKeyIsStoredInAnyResourceFile() throws Exception {
        Pattern key = Pattern.compile("sk-[A-Za-z0-9_-]{8,}");
        try (Stream<Path> files = Files.walk(Path.of("src/main/resources"))) {
            for (Path file : files.filter(Files::isRegularFile)
                    .filter(f -> f.toString().matches(".*\\.(properties|ya?ml|json|txt|md)$")).toList()) {
                assertThat(key.matcher(Files.readString(file)).find()).as(file.toString()).isFalse();
            }
        }
    }

    @Test
    void modelTimeoutHasADefaultFromAcmeConfig() {
        assertThat(llmConfig.timeout()).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void ac1TheCallTimeoutHasADefaultFromAcmeConfig() {
        assertThat(llmConfig.callTimeout()).isEqualTo(60);
    }

    @Test
    void modelTimeoutIsAppliedToTheOpenAiModel() {
        Duration applied = config.getValue("quarkus.langchain4j.openai.timeout", Duration.class);

        assertThat(applied).isEqualTo(llmConfig.timeout());
    }

    @Test
    void aGuardrailAllowsTheFirstAnswerAndOneReprompt() {
        int maxRetries = config.getValue("quarkus.langchain4j.guardrails.max-retries", Integer.class);

        assertThat(maxRetries).isEqualTo(2);
    }

    @Test
    void stubChatModelReplacesOpenAi() {
        assertThat(chatModel.chat("hello")).isEqualTo("stubbed answer");
    }
}
