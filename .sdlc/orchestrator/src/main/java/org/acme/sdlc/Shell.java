package org.acme.sdlc;

import jakarta.enterprise.context.ApplicationScoped;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Runs a command and returns its standard output; standard error goes to the terminal. */
@ApplicationScoped
public class Shell {

    public static final class Failed extends RuntimeException {
        Failed(String message) {
            super(message);
        }
    }

    public String run(Duration timeout, String stdin, List<String> command) {
        return runWithEnv(null, timeout, stdin, command);
    }

    public String runWithEnv(Map<String, String> env, Duration timeout, String stdin, List<String> command) {
        try {
            var output = Files.createTempFile("sdlc", ".out");
            try {
                ProcessBuilder builder = new ProcessBuilder(command)
                        .redirectOutput(output.toFile())
                        .redirectError(ProcessBuilder.Redirect.INHERIT);
                if (env != null) {
                    builder.environment().putAll(env);
                }
                var process = builder.start();
                try (var in = process.getOutputStream()) {
                    if (stdin != null) {
                        in.write(stdin.getBytes(StandardCharsets.UTF_8));
                    }
                }
                if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                    process.destroyForcibly();
                    throw new Failed(command.getFirst() + " timed out after " + timeout);
                }
                if (process.exitValue() != 0) {
                    throw new Failed(String.join(" ", command.subList(0, Math.min(3, command.size())))
                            + " exited with " + process.exitValue());
                }
                return Files.readString(output);
            } finally {
                Files.deleteIfExists(output);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Failed(command.getFirst() + " interrupted");
        }
    }

    public String runWithEnv(Map<String, String> env, String... command) {
        return runWithEnv(env, Duration.ofMinutes(2), null, List.of(command));
    }

    public String run(String... command) {
        return run(Duration.ofMinutes(2), null, List.of(command));
    }
}
