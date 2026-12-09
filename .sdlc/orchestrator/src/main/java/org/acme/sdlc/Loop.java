package org.acme.sdlc;

import org.acme.sdlc.Pipeline.Decision;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Runs the next actionable stage again and again until only items waiting on a human or on CI are left.
 * Pure: the command gives it the current plan and a way to run one stage.
 */
final class Loop {

    /**
     * One stage run, and what it ended in.
     */
    record Ran(Decision decision, String result) {
    }

    /**
     * An item left in the pipeline, and what a human must do for it.
     */
    record Pending(Item item, String task) {
    }

    /**
     * What the loop did, and what is left.
     */
    record Report(List<Ran> ran, List<Pending> pending) {

        String format(String repoUrl) {
            var out = new StringBuilder("Done:\n");
            if (ran.isEmpty()) {
                out.append("  Nothing was run.\n");
            }
            ran.forEach(r -> out.append("%-7s %-16s -> %s%n".formatted(name(r.decision().item()), r.decision().stage(), r.result())));
            out.append("\nPending:\n");
            if (pending.isEmpty()) {
                out.append("  Nothing pending.\n");
            }
            pending.forEach(p -> out.append("%-7s %s/%s/%d  %s%n".formatted(name(p.item()), repoUrl,
                    p.item().pr() ? "pull" : "issues", p.item().number(), p.task())));
            return out.toString();
        }
    }

    private static final String NEEDS_A_HUMAN = " needs a human: ";

    private Loop() {
    }

    /**
     * plan gives every item's decision as GitHub reports it now; run runs one stage and returns its result.
     * A stage that ends without changing its item's labels or counters is not run again: it would loop forever.
     */
    static Report drain(Supplier<List<Decision>> plan, Function<Decision, String> run) {
        var tried = new HashSet<String>();
        var ran = new ArrayList<Ran>();
        while (true) {
            var decisions = plan.get();
            var next = decisions.stream().filter(d -> d.stage() != null && !tried.contains(key(d)))
                    .min(Pipeline.ORDER);
            if (next.isEmpty()) {
                var pending = decisions.stream().filter(d -> !d.finished())
                        .sorted(Comparator.comparingInt(d -> d.item().number()))
                        .map(d -> new Pending(d.item(), d.stage() == null ? task(d)
                                : d.stage() + " ran without changing its state; check it by hand"))
                        .toList();
                return new Report(ran, pending);
            }
            var decision = next.get();
            tried.add(key(decision));
            String result;
            try {
                result = run.apply(decision);
            } catch (RuntimeException e) {
                result = "failed: " + e.getMessage();
            }
            ran.add(new Ran(decision, result));
        }
    }

    /**
     * Same key, same state: running the stage again would do what the last run did.
     */
    private static String key(Decision d) {
        return d.item().number() + " " + d.stage() + " " + new TreeSet<>(d.item().labels()) + " " + Pipeline.counters(d.item());
    }

    private static String task(Decision d) {
        var labels = d.item().labels();
        if (labels.contains(Pipeline.PAUSED)) {
            return "remove " + Pipeline.PAUSED + " to resume it";
        }
        if (labels.contains(Pipeline.REVIEW_APPROVED)) {
            return "review and merge the PR";
        }
        if (labels.contains(Pipeline.NEEDS_HUMAN)) {
            return d.item().comments().reversed().stream().filter(c -> c.body().contains(NEEDS_A_HUMAN)).findFirst()
                    .map(c -> "decide: " + c.body().substring(c.body().indexOf(NEEDS_A_HUMAN) + NEEDS_A_HUMAN.length()).strip())
                    .orElse("decide: see the item's last comments");
        }
        if (labels.contains(Pipeline.PROPOSAL_PENDING)) {
            return d.reason().startsWith("approval does not count")
                    ? "approve the proposal again: " + d.reason()
                    : "review the proposal, then add " + Pipeline.PROPOSAL_APPROVED;
        }
        return "none: " + d.reason();
    }

    static String name(Item item) {
        return (item.pr() ? "PR " : "#") + item.number();
    }
}
