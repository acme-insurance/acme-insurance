package org.acme.e2e;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Drives the Docker Compose stack of the repository root through {@code docker compose}.
 */
final class ComposeStack {

    private static final Path ROOT = Path.of("..").toAbsolutePath().normalize();

    private ComposeStack() {
    }

    /**
     * Builds and starts the stack, with the model base URL given to Claims.
     */
    static void up(String openAiBaseUrl) {
        // The applications refuse to start without a key. The fake model server ignores its value.
        run(Map.of("QUARKUS_LANGCHAIN4J_OPENAI_BASE_URL", openAiBaseUrl, "OPENAI_API_KEY", "fake-key-for-e2e"), "up", "-d", "--build", "--wait");
    }

    /**
     * Restarts the Claims container.
     */
    static void restartClaims() {
        run(Map.of(), "restart", "acme-claims");
    }

    /**
     * Stops the stack and removes its volumes.
     */
    static void down() {
        run(Map.of(), "down", "-v");
    }

    private static void run(Map<String, String> environment, String... arguments) {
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
