package org.acme.claims.llm;

import io.quarkus.arc.Unremovable;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The application starts when {@code acme.llm.call-timeout} is at least twice {@code acme.llm.timeout}.
 */
@Unremovable
@ApplicationScoped
class LlmTimeoutCheckStartupTest {

    @RegisterExtension
    static final QuarkusExtensionTest APP = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(LlmConfig.class, LlmTimeoutCheck.class, LlmTimeoutCheckStartupTest.class))
            .overrideConfigKey("acme.llm.timeout", "30s")
            .overrideConfigKey("acme.llm.call-timeout", "60")
            .overrideConfigKey("acme.llm.model-name", "m")
            .overrideConfigKey("quarkus.langchain4j.openai.api-key", "unused");

    @Test
    void ac2StartupSucceedsWhenTheCallTimeoutIsAtLeastTwiceTheModelTimeout() {
        assertThat(true).isTrue();
    }
}
