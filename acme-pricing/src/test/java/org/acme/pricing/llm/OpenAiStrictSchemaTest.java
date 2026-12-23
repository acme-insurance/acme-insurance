package org.acme.pricing.llm;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.Config;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class OpenAiStrictSchemaTest {

    @Inject
    Config config;

    @Test
    void ac1TheJsonSchemaOfAnOpenAiRequestIsStrict() {
        assertThat(config.getOptionalValue("quarkus.langchain4j.openai.chat-model.strict-json-schema", Boolean.class))
                .contains(true);
    }
}
