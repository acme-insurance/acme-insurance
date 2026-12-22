package org.acme.sdlc;

import io.quarkus.picocli.runtime.annotations.TopCommand;
import org.acme.sdlc.Pipeline.Decision;
import org.acme.sdlc.Pipeline.Outcome;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.concurrent.Callable;

@TopCommand
@Command(name = "sdlc", mixinStandardHelpOptions = true,
        description = "Routes issues and pull requests through the sdlc: label pipeline. Run it in the repository.",
        subcommands = {SdlcCommand.Status.class, SdlcCommand.Next.class, SdlcCommand.Run.class, SdlcCommand.Drain.class})
public class SdlcCommand {

    @Command(name = "status", description = "Every issue and PR in the pipeline, by state.")
    static class Status implements Runnable {

        private final GitHub github;

        Status(GitHub github) {
            this.github = github;
        }

        @Override
        public void run() {
            var byState = new TreeMap<Integer, List<String>>();
            for (var item : github.list(false)) {
                var state = Pipeline.STATES.stream().filter(item.labels()::contains).findFirst().orElse("(no state label)");
                int order = Pipeline.STATES.indexOf(state);
                byState.computeIfAbsent(order < 0 ? Integer.MAX_VALUE : order, k -> new ArrayList<>()).add(
                        "%s  %-6s %s%s".formatted(state, (item.pr() ? "PR " : "#") + item.number(), item.title(),
                                item.labels().contains(Pipeline.PAUSED) ? "  [paused]" : ""));
            }
            if (byState.isEmpty()) {
                System.out.println("Nothing in the pipeline.");
            }
            byState.values().forEach(lines -> lines.forEach(System.out::println));
        }
    }

    @Command(name = "next", description = "What would run next, and why. Runs nothing.")
    static class Next implements Runnable {

        private final Pipeline pipeline;
        private final Planner planner;

        Next(GitHub github, SdlcConfig config) {
            this.pipeline = new Pipeline(config.maintainers(), config.mention());
            this.planner = planner(github, pipeline, config);
        }

        @Override
        public void run() {
            var runnable = new ArrayList<Decision>();
            for (var decision : planner.plan()) {
                var item = decision.item();
                pipeline.invalidHumanLabels(item).forEach(label ->
                        System.out.printf("%s: %s was not added by a maintainer; run would remove it%n", name(item), label));
                if (decision.stage() != null) {
                    runnable.add(decision);
                } else if (!decision.finished()) {
                    System.out.printf("waits  %-6s %s%n", name(item), decision.reason());
                }
            }
            runnable.sort(Pipeline.ORDER);
            if (runnable.isEmpty()) {
                System.out.println("Nothing to run.");
            }
            for (int i = 0; i < runnable.size(); i++) {
                var d = runnable.get(i);
                System.out.printf("%s  %-6s %-14s %s%n", i == 0 ? "NEXT " : "then ", name(d.item()), d.stage(), d.reason());
            }
            if (!runnable.isEmpty()) {
                var next = runnable.getFirst();
                System.out.printf("%nRun it with: just run %d %s%n", next.item().number(), next.stage());
            }
        }
    }

    @Command(name = "run", description = "Run one stage for one item, then stop.")
    static class Run implements Callable<Integer> {

        @Parameters(index = "0", description = "Issue or PR number.")
        int number;

        @Parameters(index = "1", description = "Stage: ${COMPLETION-CANDIDATES}", completionCandidates = Stages.class)
        String stage;

        private final GitHub github;
        private final Isx isx;
        private final SdlcConfig config;
        private final Pipeline pipeline;

        Run(GitHub github, Isx isx, SdlcConfig config) {
            this.github = github;
            this.isx = isx;
            this.config = config;
            this.pipeline = new Pipeline(config.maintainers(), config.mention());
        }

        @Override
        public Integer call() {
            var result = execute(number, stage);
            return result == null ? 1 : result.equals(Pipeline.NEEDS_HUMAN) ? 2 : 0;
        }

        /**
         * Runs the stage and returns the item's new state, "done" when it kept its state, or null when nothing ran.
         */
        String execute(int number, String stage) {
            var item = github.load(number);
            var invalid = pipeline.invalidHumanLabels(item);
            for (var label : invalid) {
                github.removeLabel(item, label);
                github.comment(number, "Removed `" + label + "`: it counts only when a maintainer adds it.");
                System.out.printf("%s: removed %s, not added by a maintainer%n", name(item), label);
            }
            if (!invalid.isEmpty()) {
                item = github.load(number);
            }
            var decision = pipeline.decide(item);
            if (!stage.equals(decision.stage())) {
                System.err.printf("%s: %s is not eligible; %s%n", name(item),
                        stage, decision.stage() == null ? decision.reason() : "next is " + decision.stage() + " (" + decision.reason() + ")");
                return null;
            }
            if (!Pipeline.PLAIN_STAGES.contains(stage)
                    && !github.hasFile(".claude/skills/sdlc-" + stage + "/SKILL.md")) {
                System.err.printf("%s: no .claude/skills/sdlc-%s/SKILL.md on the default branch; nothing run%n", name(item), stage);
                return null;
            }
            var start = Instant.now();
            double cost = 0;
            Isx.Result run = null;
            List<Outcome> outcomes;
            try {
                if (stage.equals("escalate")) {
                    outcomes = List.of(pipeline.escalate(item, decision.reason()));
                } else if (Pipeline.PLAIN_STAGES.contains(stage)) {
                    outcomes = pipeline.after(item, stage, null);
                } else {
                    if (Pipeline.COUNTED.contains(stage)) {
                        github.bump(item, stage);
                    }
                    var rules = stage.equals("review") ? github.file(Pipeline.REVIEW_RULES) : null;
                    run = isx.run(stage, number);
                    cost = run.parsed().cost();
                    if (run.parsed().failure() != null) {
                        throw new IllegalStateException(run.parsed().failure());
                    }
                    outcomes = pipeline.after(item, stage, Json.lastObject(run.parsed().text()).orElse(null));
                    if (rules != null) {
                        Pipeline.checkRulesRead(outcomes, run.parsed().hasRead(rules));
                    }
                }
            } catch (RuntimeException e) {
                // Bad output or a failed agent run: never retried blindly.
                outcomes = List.of(pipeline.escalate(item, stage + " failed: " + e.getMessage()
                        + (run == null ? "" : " (agent output: `" + run.raw() + "`)")));
            }
            outcomes.forEach(github::apply);
            // Follow-ups label other items and leave this one's state alone.
            var result = outcomes.isEmpty() || outcomes.getFirst().state() == null ? "done" : outcomes.getFirst().state();
            log(name(item), stage, Duration.between(start, Instant.now()), cost, result);
            System.out.printf("%s: %s -> %s%n", name(item), stage, result);
            return result;
        }

        private void log(String item, String stage, Duration duration, double cost, String outcome) {
            var line = String.format(Locale.ROOT, "%s\t%s\t%s\t%ds\t$%.2f\t%s%n",
                    Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS), item, stage, duration.toSeconds(), cost, outcome);
            try {
                Files.createDirectories(config.runLog().getParent());
                Files.writeString(config.runLog(), line, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    static class Stages extends ArrayList<String> {
        Stages() {
            super(Pipeline.STAGES);
        }
    }

    @Command(name = "loop", description = "Run what next picks, again and again, until only items waiting on a human"
            + " or on CI are left; then report what ran and what each pending item needs.")
    static class Drain implements Runnable {

        @Option(names = {"-p", "--parallel"}, defaultValue = "1",
                description = "Stages run at once, each on a different item (default: ${DEFAULT-VALUE}).")
        int parallel;

        private final GitHub github;
        private final Planner planner;
        private final Run run;

        Drain(GitHub github, SdlcConfig config, Run run) {
            this.github = github;
            this.planner = planner(github, new Pipeline(config.maintainers(), config.mention()), config);
            this.run = run;
        }

        @Override
        public void run() {
            var report = Loop.drain(planner::plan, d -> {
                var result = run.execute(d.item().number(), d.stage());
                return result == null ? "not run" : result;
            }, parallel);
            System.out.printf("%n%s", report.format(github.repoUrl()));
        }
    }

    /**
     * Plans from what GitHub reports now; finished merged PRs are remembered next to the run log.
     */
    private static Planner planner(GitHub github, Pipeline pipeline, SdlcConfig config) {
        return new Planner(() -> github.list(true), github::load, pipeline,
                new Planner.Finished(config.runLog().resolveSibling("finished-prs.txt")));
    }

    private static String name(Item item) {
        return Loop.name(item);
    }
}
