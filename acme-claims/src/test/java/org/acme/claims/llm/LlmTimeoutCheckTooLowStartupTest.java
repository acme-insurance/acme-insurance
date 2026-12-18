package org.acme.claims.llm;

import io.quarkus.test.QuarkusExtensionTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The application does not start when {@code acme.llm.call-timeout} is lower than twice
 * {@code acme.llm.timeout}.
 */
class LlmTimeoutCheckTooLowStartupTest {

    @RegisterExtension
    static final QuarkusExtensionTest APP = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(LlmConfig.class, LlmTimeoutCheck.class))
            .overrideConfigKey("acme.llm.timeout", "30s")
            .overrideConfigKey("acme.llm.call-timeout", "59")
            .overrideConfigKey("acme.llm.model-name", "m")
            .overrideConfigKey("quarkus.langchain4j.openai.api-key", "unused")
            .assertException(failure -> {
                Throwable cause = failure;
                while (cause.getCause() != null && !(cause instanceof IllegalStateException)) {
                    cause = cause.getCause();
                }
                assertThat(cause).isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("acme.llm.call-timeout").hasMessageContaining("acme.llm.timeout");
            });

    @Test
    void ac1StartupFailsAndNamesBothKeys() {
        // assertException checks the failure; the test body never runs when startup fails.
    }
}
