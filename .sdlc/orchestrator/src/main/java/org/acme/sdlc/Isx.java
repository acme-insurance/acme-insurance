package org.acme.sdlc;

import jakarta.enterprise.context.ApplicationScoped;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** Runs one stage's agent in a fresh isx instance, then destroys the instance. */
@ApplicationScoped
public class Isx {

    /**
     * text is every assistant text block of the run; cost is in US dollars; raw is the file holding claude's whole
     * answer; failure is null when the run ended normally, otherwise why it did not.
     */
    public record Result(String text, double cost, Path raw, String failure) {
    }

    private final Shell shell;
    private final SdlcConfig config;

    public Isx(Shell shell, SdlcConfig config) {
        this.shell = shell;
        this.config = config;
    }

    public Result run(String stage, int number) {
        var name = "sdlc-%d-%s-%d".formatted(number, stage, Instant.now().getEpochSecond());
        shell.run(Duration.ofMinutes(10), null, List.of("isx", "branch", "--from", config.template(), "--format", "plain",
                "--purpose", "sdlc " + stage + " #" + number, name));
        try {
            // The instance is the sandbox, so the agent runs without permission prompts.
            // Testcontainers' Ryuk reaper cannot start under incus (/dev/.incus-mounts: permission denied);
            // the instance is destroyed after the run, so nothing is left to reap.
            // A command moved to the background is killed when the agent ends its turn, and the run then has no result:
            // keep commands in the foreground, for up to 50 minutes (under the default sdlc.stage-timeout).
            var out = shell.run(config.stageTimeout(), null, List.of("isx", "exec", name, "--", "bash", "-lc",
                    "export TESTCONTAINERS_RYUK_DISABLED=true CLAUDE_CODE_DISABLE_BACKGROUND_TASKS=1"
                            + " BASH_DEFAULT_TIMEOUT_MS=3000000 BASH_MAX_TIMEOUT_MS=3000000 && git pull -q --ff-only"
                            + " && claude -p '/sdlc-%s %d' --output-format stream-json --verbose --dangerously-skip-permissions"
                            .formatted(stage, number)));
            var raw = keep(name, out);
            var parsed = Transcript.parse(out);
            return new Result(parsed.text(), parsed.cost(), raw, parsed.failure());
        } finally {
            shell.run(Duration.ofMinutes(5), null, List.of("isx", "destroy", "--skip-confirmation", name));
        }
    }

    /** Saves the agent's raw answer next to the run log, so a failed run can be diagnosed. */
    private Path keep(String name, String out) {
        var file = config.runLog().resolveSibling("runs").resolve(name + ".json");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return file;
    }
}
