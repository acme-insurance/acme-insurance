package org.acme.promptversion;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.List;

import org.acme.claims.customerview.CustomerViewAgent;
import org.acme.claims.damage.DamageAgent;
import org.acme.claims.estimate.EstimateAgent;
import org.acme.claims.fraud.FraudAgent;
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

    @Test
    void everyAgentHasANonBlankVersion() {
        assertThat(versions.of(EstimateAgent.class)).isNotBlank();
        assertThat(versions.of(DamageAgent.class)).isNotBlank();
        assertThat(versions.of(FraudAgent.class)).isNotBlank();
        assertThat(versions.of(CustomerViewAgent.class)).isNotBlank();
    }

    @Test
    void agentVersionsDifferFromEachOther() {
        List<String> all = List.of(
                versions.of(EstimateAgent.class),
                versions.of(DamageAgent.class),
                versions.of(FraudAgent.class),
                versions.of(CustomerViewAgent.class));

        assertThat(new HashSet<>(all)).hasSameSizeAs(all);
    }
}
