package org.acme.claims;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.List;

import org.acme.claims.customerview.CustomerViewAgent;
import org.acme.claims.damage.DamageAgent;
import org.acme.claims.estimate.EstimateAgent;
import org.acme.claims.fraud.FraudAgent;
import org.acme.promptversion.HashedPromptVersions;
import org.acme.promptversion.PromptVersions;
import org.junit.jupiter.api.Test;

/**
 * Tests the prompt versions of the claims agents without CDI and without a model.
 */
class ClaimsAgentPromptVersionsTest {

    private final PromptVersions versions = new HashedPromptVersions();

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
