package org.acme.llm;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/**
 * Configuration of the {@link StubChatModel} shared by the tests of all modules.
 */
@ConfigMapping(prefix = "acme.test.stub-chat-model")
public interface StubChatModelConfig {

    /**
     * Answer of the stub when a test programs none. An application sets it in its test configuration.
     */
    @WithDefault("stubbed answer")
    String defaultAnswer();
}
