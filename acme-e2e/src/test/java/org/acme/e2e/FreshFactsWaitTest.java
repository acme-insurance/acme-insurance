package org.acme.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Runs {@code demo/fresh-facts.sh} with a fake {@code docker} that plays the Claims database, and checks the wait for
 * Claims to lose the coverage. It needs no Compose stack.
 */
class FreshFactsWaitTest {

    private static final Path SCRIPT = Path.of("..", "demo", "fresh-facts.sh").toAbsolutePath().normalize();

    /**
     * Answers {@code psql} like the Claims database: the coverage is there until the DELETE in the Policy database,
     * then {@code CLAIMS_AFTER} decides: {@code fail} makes psql fail, {@code empty} returns no row.
     */
    private static final String FAKE_DOCKER = """
            #!/usr/bin/env bash
            sql="${@: -1}"
            case "$sql" in
              DELETE*) touch "$FAKE_STATE/deleted"; exit 0 ;;
              *coverage_read*)
                if [ ! -e "$FAKE_STATE/deleted" ]; then echo COMPREHENSIVE; exit 0; fi
                if [ "$CLAIMS_AFTER" = fail ]; then echo "psql: connection refused" >&2; exit 2; fi
                exit 0 ;;
            esac
            exit 0
            """;

    @Test
    void ac1WhenPsqlFailsTheWaitContinuesUntilItsTimeout(@TempDir Path dir) throws Exception {
        Result result = run(dir, "fail");

        assertThat(result.exitCode()).as(result.output()).isNotZero();
        assertThat(result.output()).contains("did not reach Claims").doesNotContain("Claims saw the change");
    }

    @Test
    void ac2WhenTheReadTableHasNoRowTheWaitEndsAndPrintsTheDelay(@TempDir Path dir) throws Exception {
        Result result = run(dir, "empty");

        assertThat(result.output()).contains("Claims saw the change after").doesNotContain("did not reach Claims");
    }

    private Result run(Path dir, String claimsAfter) throws IOException, InterruptedException {
        Path bin = Files.createDirectory(dir.resolve("bin"));
        Path docker = Files.writeString(bin.resolve("docker"), FAKE_DOCKER);
        assertThat(docker.toFile().setExecutable(true)).isTrue();
        Path clock = Files.writeString(dir.resolve("clock.sh"), "sleep() { SECONDS=$((SECONDS + 30)); }\n");
        Path state = Files.createDirectory(dir.resolve("state"));
        ProcessBuilder builder = new ProcessBuilder("bash", SCRIPT.toString(), "--no-pause").redirectErrorStream(true);
        Map<String, String> env = builder.environment();
        env.put("PATH", bin + ":" + env.get("PATH"));
        env.put("BASH_ENV", clock.toString());
        env.put("FAKE_STATE", state.toString());
        env.put("CLAIMS_AFTER", claimsAfter);
        env.put("CLAIMS_URL", "http://127.0.0.1:1");
        env.remove("ACME_DEMO_TIMEOUT_SECONDS");
        Process process = builder.start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(process.waitFor(2, TimeUnit.MINUTES)).isTrue();
        return new Result(process.exitValue(), output);
    }

    private record Result(int exitCode, String output) {
    }
}
