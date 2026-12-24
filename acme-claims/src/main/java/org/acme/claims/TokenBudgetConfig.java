package org.acme.claims;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import jakarta.validation.constraints.Min;

/**
 * Settings of the token budget of a claim.
 */
@ConfigMapping(prefix = "acme.claims")
public interface TokenBudgetConfig {

    /**
     * How many tokens, input and output, the agent calls of one claim may spend. Once the claim has reached it, its
     * assessment stops before the next agent step.
     */
    @WithDefault("50000")
    @Min(1)
    long tokenBudget();
}
