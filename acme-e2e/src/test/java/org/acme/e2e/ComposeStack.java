package org.acme.e2e;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.format.DateTimeParseException;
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
    private static final Path LOGS_DIRECTORY = Path.of("target", "compose-logs");

    static final Duration UP_TIMEOUT = Duration.ofMinutes(10);
    static final Duration SHORT_TIMEOUT = Duration.ofMinutes(2);
    static final String TIMEOUT_PROPERTY = "acme.e2e.compose.timeout";
    private static final String FAKE_OPENAI_KEY = "fake-key-for-e2e";

    /**
     * Runs one command. A test gives its own to record the timeout instead of starting a process.
     */
    @FunctionalInterface
    interface Runner {

        void run(Duration timeout, Map<String, String> environment, List<String> command, ProcessBuilder.Redirect output);
    }

    private ComposeStack() {
    }

    /**
     * Builds and starts the stack on empty volumes, with the model base URL given to Claims, Pricing and CRM. A stack that is
     * already there is removed first, with its volumes.
     */
    static void up(String openAiBaseUrl) {
        up(openAiBaseUrl, Map.of());
    }

    /**
     * Builds and starts the stack, with the model base URL given to Claims, Pricing and CRM, and extra environment variables
     * for {@code docker compose}.
     */
    static void up(String openAiBaseUrl, Map<String, String> extraEnvironment) {
        up(openAiBaseUrl, extraEnvironment, ComposeStack::run);
    }

    /**
     * Same as {@link #up(String, Map)}, with the given runner.
     */
    static void up(String openAiBaseUrl, Map<String, String> extraEnvironment, Runner runner) {
        // The applications refuse to start without a key. The fake model server ignores its value.
        Map<String, String> environment = new HashMap<>(extraEnvironment);
        environment.put("QUARKUS_LANGCHAIN4J_OPENAI_BASE_URL", openAiBaseUrl);
        environment.put("OPENAI_API_KEY", FAKE_OPENAI_KEY);
        // PostgreSQL runs its init scripts only on an empty volume: a stack left from older code would miss new databases.
        runner.run(shortTimeout(), environment, composeCommand("down", "-v"), ProcessBuilder.Redirect.INHERIT);
        runner.run(upTimeout(), environment, composeCommand("up", "-d", "--build", "--wait"), ProcessBuilder.Redirect.INHERIT);
    }

    /**
     * Restarts the Claims container.
     */
    static void restartClaims() {
        restartClaims(ComposeStack::run);
    }

    /**
     * Same as {@link #restartClaims()}, with the given runner.
     */
    static void restartClaims(Runner runner) {
        runner.run(shortTimeout(), Map.of(), composeCommand("restart", "acme-claims"), ProcessBuilder.Redirect.INHERIT);
    }

    /**
     * Stops one container of the stack, for example {@code acme-crm}.
     */
    static void stop(String service) {
        stop(service, ComposeStack::run);
    }

    /**
     * Same as {@link #stop(String)}, with the given runner.
     */
    static void stop(String service, Runner runner) {
        runner.run(shortTimeout(), Map.of(), composeCommand("stop", service), ProcessBuilder.Redirect.INHERIT);
    }

    /**
     * Stops the stack and removes its volumes.
     */
    static void down(Class<?> testClass) {
        down(testClass, ComposeStack::run);
    }

    /**
     * Same as {@link #down(Class)}, with the given runner.
     */
    static void down(Class<?> testClass, Runner runner) {
        down(testClass, LOGS_DIRECTORY, composeCommand("logs", "--no-color"), composeCommand("down", "-v"), runner);
    }

    /**
     * Saves the logs, then runs the down command. Both commands are given, so a test can replace them. A failure to
     * save the logs is reported on the standard error and never stops the removal. When the thread is interrupted
     * during the logs step, the removal still runs and the interrupt flag is set again when this method returns.
     */
    static void down(Class<?> testClass, Path logDirectory, List<String> logsCommand, List<String> downCommand) {
        down(testClass, logDirectory, logsCommand, downCommand, ComposeStack::run);
    }

    private static void down(Class<?> testClass, Path logDirectory, List<String> logsCommand, List<String> downCommand,
            Runner runner) {
        try {
            Files.createDirectories(logDirectory);
            // Append: a class that starts the stack once per test gets the logs of each run.
            Path file = logDirectory.resolve(testClass.getName() + ".log");
            runner.run(shortTimeout(), Map.of(), logsCommand, ProcessBuilder.Redirect.appendTo(file.toFile()));
        } catch (IOException | RuntimeException e) {
            System.err.println("Could not save the logs of " + testClass.getName() + ": " + e);
        }
        // run sets the flag again when it is interrupted, and the down command would fail at once with it set.
        boolean interrupted = Thread.interrupted();
        try {
            runner.run(shortTimeout(), Map.of(), downCommand, ProcessBuilder.Redirect.INHERIT);
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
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
        if (override == null) {
            return defaultTimeout;
        }
        Duration parsed;
        try {
            parsed = Duration.parse(override);
        } catch (DateTimeParseException e) {
            throw new IllegalStateException(invalid(override) + ": not an ISO-8601 duration such as PT10M", e);
        }
        if (parsed.isZero() || parsed.isNegative()) {
            throw new IllegalStateException(invalid(override) + ": the duration must be positive");
        }
        return parsed;
    }

    private static String invalid(String value) {
        return "Invalid " + TIMEOUT_PROPERTY + " '" + value + "'";
    }

    /**
     * Runs a command and fails when it does not exit 0 within the timeout. A command that outlives the timeout is destroyed.
     */
    static void run(Duration timeout, Map<String, String> environment, List<String> command) {
        run(timeout, environment, command, ProcessBuilder.Redirect.INHERIT);
    }

    private static void run(Duration timeout, Map<String, String> environment, List<String> command,
            ProcessBuilder.Redirect output) {
        String text = String.join(" ", command);
        ProcessBuilder builder = new ProcessBuilder(command).directory(ROOT.toFile()).redirectInput(ProcessBuilder.Redirect.INHERIT)
                .redirectOutput(output).redirectError(ProcessBuilder.Redirect.INHERIT);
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

    /**
     * Starts only the given services and waits until they are healthy. Nothing is built.
     */
    static void upServices(String... services) {
        List<String> arguments = new ArrayList<>(List.of("up", "-d", "--wait"));
        arguments.addAll(List.of(services));
        compose(upTimeout(), Map.of("OPENAI_API_KEY", FAKE_OPENAI_KEY), arguments.toArray(String[]::new));
    }

    /**
     * Stops and removes the containers, and keeps the volumes.
     */
    static void downKeepingVolumes() {
        compose(shortTimeout(), Map.of(), "down");
    }

    /**
     * Removes the containers and the volumes, so the next start is on an empty volume.
     */
    static void removeVolumes() {
        compose(shortTimeout(), Map.of(), "down", "-v");
    }

    /**
     * Runs a SQL query in a database of the PostgreSQL service, and returns its rows, one line each, columns separated by
     * a pipe.
     */
    static List<String> query(String database, String sql) {
        Path output = null;
        try {
            output = Files.createTempFile("psql", ".out");
            run(shortTimeout(), Map.of("OPENAI_API_KEY", FAKE_OPENAI_KEY),
                    composeCommand("exec", "-T", "postgres", "psql", "-U", "acme", "-d", database, "-tA", "-c", sql),
                    ProcessBuilder.Redirect.to(output.toFile()));
            return Files.readAllLines(output).stream().filter(line -> !line.isBlank()).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            if (output != null) {
                output.toFile().delete();
            }
        }
    }

    private static void compose(Duration timeout, Map<String, String> environment, String... arguments) {
        run(timeout, environment, composeCommand(arguments));
    }

    private static List<String> composeCommand(String... arguments) {
        List<String> command = new ArrayList<>(List.of("docker", "compose"));
        command.addAll(List.of(arguments));
        return command;
    }
}
