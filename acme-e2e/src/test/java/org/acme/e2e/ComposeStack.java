package org.acme.e2e;

/**
 * Drives the Docker Compose stack of the repository root through {@code docker compose}.
 */
final class ComposeStack {

    private ComposeStack() {
    }

    /**
     * Builds and starts the stack, with the model base URL given to Claims.
     */
    static void up(String openAiBaseUrl) {
        throw new UnsupportedOperationException("not implemented");
    }

    /**
     * Restarts the Claims container.
     */
    static void restartClaims() {
        throw new UnsupportedOperationException("not implemented");
    }

    /**
     * Stops the stack and removes its volumes.
     */
    static void down() {
        throw new UnsupportedOperationException("not implemented");
    }
}
