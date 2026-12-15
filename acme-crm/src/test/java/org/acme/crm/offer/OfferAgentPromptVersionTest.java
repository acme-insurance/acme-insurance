package org.acme.crm.offer;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import org.acme.promptversion.HashedPromptVersions;
import org.acme.promptversion.PromptVersions;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests the prompt version of the offer agent without CDI and without a model.
 */
class OfferAgentPromptVersionTest {

    /**
     * An AI Service with another prompt, to compare versions.
     */
    interface OtherAgent {

        @SystemMessage("You score how suspicious an insurance claim looks.")
        @UserMessage("Facts: {facts}")
        String score(String facts);
    }

    private final PromptVersions versions = new HashedPromptVersions();

    @Test
    void ac5_theOfferAgentHasANonBlankVersion() {
        assertThat(versions.of(OfferAgent.class)).isNotBlank();
    }

    @Test
    void ac5_theVersionDiffersFromTheVersionOfAnotherPrompt() {
        assertThat(versions.of(OfferAgent.class)).isNotEqualTo(versions.of(OtherAgent.class));
    }
}
