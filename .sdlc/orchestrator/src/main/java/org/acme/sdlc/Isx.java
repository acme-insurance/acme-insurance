package org.acme.sdlc;

import jakarta.enterprise.context.ApplicationScoped;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** Runs one stage's agent in a fresh isx instance, then destroys the instance. */
@ApplicationScoped
public class Isx {

    /** text is the agent's final message; cost is in US dollars. */
    public record Result(String text, double cost) {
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
            var out = shell.run(config.stageTimeout(), null, List.of("isx", "exec", name, "--", "bash", "-lc",
                    "git pull -q --ff-only && claude -p '/sdlc-%s %d' --output-format json --dangerously-skip-permissions"
                            .formatted(stage, number)));
            var result = Json.MAPPER.readTree(out);
            return new Result(result.path("result").asString(), result.path("total_cost_usd").asDouble());
        } finally {
            shell.run(Duration.ofMinutes(5), null, List.of("isx", "destroy", "--skip-confirmation", name));
        }
    }
}
