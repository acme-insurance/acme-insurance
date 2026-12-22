package org.acme.e2e;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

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
     * Builds and starts the stack, with the model base URL given to Claims and CRM.
     */
    static void up(String openAiBaseUrl) {
        up(openAiBaseUrl, Map.of());
    }

    /**
     * Builds and starts the stack, with the model base URL given to Claims and CRM and extra environment variables
     * for {@code docker compose}.
     */
    static void up(String openAiBaseUrl, Map<String, String> extraEnvironment) {
        // The applications refuse to start without a key. The fake model server ignores its value.
        Map<String, String> environment = new HashMap<>(extraEnvironment);
        environment.put("QUARKUS_LANGCHAIN4J_OPENAI_BASE_URL", openAiBaseUrl);
        environment.put("OPENAI_API_KEY", "fake-key-for-e2e");
        compose(upTimeout(), environment, "up", "-d", "--build", "--wait");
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
    static void down(Class<?> testClass) {
        throw new UnsupportedOperationException();
    }

    /**
     * Saves the logs, then runs the down command. Both commands are given, so a test can replace them.
     */
    static void down(Class<?> testClass, Path logDirectory, List<String> logsCommand, List<String> downCommand) {
        throw new UnsupportedOperationException();
    }

    /**
     * The timeout of {@code up}: the system property when set, else {@link #UP_TIMEOUT}.
     */
    static Duration upTimeout() {
        return timeout(UP_TIMEOUT);
    }

    /**
     * The timeout of {@code restart} and {@code down}: the system property when set, else {@link #SHORT_TIMEOUT}.
     */
    static Duration shortTimeout() {
        return timeout(SHORT_TIMEOUT);
    }

    private static Duration timeout(Duration defaultTimeout) {
        String override = System.getProperty(TIMEOUT_PROPERTY);
        return override == null ? defaultTimeout : Duration.parse(override);
    }

    /**
     * Runs a command and fails when it does not exit 0 within the timeout. A command that outlives the timeout is destroyed.
     */
    static void run(Duration timeout, Map<String, String> environment, List<String> command) {
        String text = String.join(" ", command);
        ProcessBuilder builder = new ProcessBuilder(command).directory(ROOT.toFile()).inheritIO();
        builder.environment().putAll(environment);
        Process process = null;
        try {
            process = builder.start();
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                destroy(process);
                throw new IllegalStateException(text + " did not exit within " + timeout);
            }
            if (process.exitValue() != 0) {
                throw new IllegalStateException(text + " exited with " + process.exitValue());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            if (process != null) {
                destroy(process);
            }
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static void destroy(Process process) {
        process.descendants().forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
    }

    private static void compose(Duration timeout, Map<String, String> environment, String... arguments) {
        List<String> command = new ArrayList<>(List.of("docker", "compose"));
        command.addAll(List.of(arguments));
        run(timeout, environment, command);
    }
}
