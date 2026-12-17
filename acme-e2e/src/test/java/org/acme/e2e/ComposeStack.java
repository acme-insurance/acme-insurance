package org.acme.e2e;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Drives the Docker Compose stack of the repository root through {@code docker compose}.
 */
final class ComposeStack {

    private static final Path ROOT = Path.of("..").toAbsolutePath().normalize();

    static final Duration UP_TIMEOUT = Duration.ofMinutes(10);
    static final Duration SHORT_TIMEOUT = Duration.ofMinutes(2);
    static final String TIMEOUT_PROPERTY = "acme.e2e.compose.timeout";

    private ComposeStack() {
    }

    /**
     * Builds and starts the stack, with the model base URL given to Claims.
     */
    static void up(String openAiBaseUrl) {
        // The applications refuse to start without a key. The fake model server ignores its value.
        compose(upTimeout(), Map.of("QUARKUS_LANGCHAIN4J_OPENAI_BASE_URL", openAiBaseUrl, "OPENAI_API_KEY", "fake-key-for-e2e"), "up", "-d", "--build", "--wait");
    }

    /**
     * Restarts the Claims container.
     */
    static void restartClaims() {
        compose(shortTimeout(), Map.of(), "restart", "acme-claims");
    }

    /**
     * Stops the stack and removes its volumes.
     */
    static void down() {
        compose(shortTimeout(), Map.of(), "down", "-v");
    }

    /**
     * The timeout of {@code up}: the system property when set, else {@link #UP_TIMEOUT}.
     */
    static Duration upTimeout() {
        throw new UnsupportedOperationException();
    }

    /**
     * The timeout of {@code restart} and {@code down}: the system property when set, else {@link #SHORT_TIMEOUT}.
     */
    static Duration shortTimeout() {
        throw new UnsupportedOperationException();
    }

    /**
     * Runs a command and fails when it does not exit 0 within the timeout.
     */
    static void run(Duration timeout, Map<String, String> environment, List<String> command) {
        throw new UnsupportedOperationException();
    }

    private static void compose(Duration timeout, Map<String, String> environment, String... arguments) {
        List<String> command = new ArrayList<>(List.of("docker", "compose"));
        command.addAll(List.of(arguments));
        ProcessBuilder builder = new ProcessBuilder(command).directory(ROOT.toFile()).inheritIO();
        builder.environment().putAll(environment);
        try {
            int exit = builder.start().waitFor();
            if (exit != 0) {
                throw new IllegalStateException(String.join(" ", command) + " exited with " + exit);
            }
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
