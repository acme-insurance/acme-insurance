package org.acme.promptversion;

import static org.assertj.core.api.Assertions.assertThat;


import org.junit.jupiter.api.Test;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;

/**
 * Tests the prompt version without CDI and without a model.
 */
class HashedPromptVersionsTest {

    private final PromptVersions versions = new HashedPromptVersions();

    interface BaseAgent {
        @SystemMessage("You are a clerk.")
        @UserMessage("Read {text}")
        String run(String text);
    }

    interface SameAsBaseAgent {
        @SystemMessage("You are a clerk.")
        @UserMessage("Read {text}")
        String run(String text);
    }

    interface OtherSystemAgent {
        @SystemMessage("You are a judge.")
        @UserMessage("Read {text}")
        String run(String text);
    }

    interface OtherUserAgent {
        @SystemMessage("You are a clerk.")
        @UserMessage("Summarise {text}")
        String run(String text);
    }

    @Test
    void differentSystemMessagesGiveDifferentVersions() {
        assertThat(versions.of(OtherSystemAgent.class)).isNotEqualTo(versions.of(BaseAgent.class));
    }

    @Test
    void sameTemplatesGiveEqualVersions() {
        assertThat(versions.of(SameAsBaseAgent.class)).isEqualTo(versions.of(BaseAgent.class));
        assertThat(versions.of(BaseAgent.class)).isEqualTo(versions.of(BaseAgent.class));
    }

    @Test
    void differentUserMessagesGiveDifferentVersions() {
        assertThat(versions.of(OtherUserAgent.class)).isNotEqualTo(versions.of(BaseAgent.class));
    }
}
