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

/**
 * Runs a command and returns its standard output. Standard error goes to the terminal once the command ends, so the
 * output of commands run in parallel does not interleave, and a failure keeps it to tell a network error from a real one.
 */
@ApplicationScoped
public class Shell {

    public static final class Failed extends RuntimeException {

        private final String stderr;

        Failed(String message, String stderr) {
            super(message);
            this.stderr = stderr;
        }

        Failed(String message) {
            this(message, "");
        }

        /**
         * What the command wrote on standard error; empty when it was interrupted.
         */
        public String stderr() {
            return stderr;
        }
    }

    public String run(Duration timeout, String stdin, List<String> command) {
        return runWithEnv(null, timeout, stdin, command);
    }

    public String runWithEnv(Map<String, String> env, Duration timeout, String stdin, List<String> command) {
        try {
            var output = Files.createTempFile("sdlc", ".out");
            var error = Files.createTempFile("sdlc", ".err");
            try {
                ProcessBuilder builder = new ProcessBuilder(command)
                        .redirectOutput(output.toFile())
                        .redirectError(error.toFile());
                if (env != null) {
                    builder.environment().putAll(env);
                }
                var process = builder.start();
                try (var in = process.getOutputStream()) {
                    if (stdin != null) {
                        in.write(stdin.getBytes(StandardCharsets.UTF_8));
                    }
                }
                boolean ended = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
                if (!ended) {
                    process.destroyForcibly().waitFor();
                }
                var stderr = Files.readString(error);
                System.err.print(stderr);
                if (!ended) {
                    throw new Failed(command.getFirst() + " timed out after " + timeout, stderr);
                }
                if (process.exitValue() != 0) {
                    throw new Failed(String.join(" ", command.subList(0, Math.min(3, command.size())))
                            + " exited with " + process.exitValue(), stderr);
                }
                return Files.readString(output);
            } finally {
                Files.deleteIfExists(output);
                Files.deleteIfExists(error);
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
