package org.acme.llm;

/**
 * Checks at startup that no configured model price is negative.
 */
public final class LlmPriceCheck {

    private LlmPriceCheck() {
    }

    /**
     * Fails when a price is negative.
     *
     * @param config the LLM configuration
     * @throws IllegalStateException naming the configuration key of the first negative price
     */
    public static void check(LlmConfig config) {
        throw new UnsupportedOperationException();
    }
}
