package org.acme.llm;

import java.math.BigDecimal;

import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;

/**
 * Checks at startup that no configured model price is negative.
 */
@ApplicationScoped
public class LlmPriceCheck {

    private final LlmConfig config;

    /**
     * Creates the check.
     *
     * @param config the LLM configuration
     */
    public LlmPriceCheck(LlmConfig config) {
        this.config = config;
    }

    /**
     * Runs the check when the application starts.
     *
     * @param event the startup event
     */
    void onStart(@Observes StartupEvent event) {
        check(config);
    }

    /**
     * Fails when a price is negative.
     *
     * @param config the LLM configuration
     * @throws IllegalStateException naming the configuration key of the first negative price
     */
    public static void check(LlmConfig config) {
        config.prices().forEach((model, price) -> {
            require(model, "input-per-million", price.inputPerMillion());
            require(model, "output-per-million", price.outputPerMillion());
        });
    }

    private static void require(String model, String name, BigDecimal value) {
        if (value.signum() < 0) {
            throw new IllegalStateException("acme.llm.prices.\"" + model + "\"." + name + " must be at least 0, but is "
                    + value.toPlainString());
        }
    }
}
