package org.acme.sdlc;

import org.acme.sdlc.Item.Ci;
import org.acme.sdlc.Item.Comment;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.acme.sdlc.PipelineTest.BOT;
import static org.acme.sdlc.PipelineTest.MAINTAINER;
import static org.acme.sdlc.PipelineTest.T0;
import static org.acme.sdlc.PipelineTest.admitted;
import static org.assertj.core.api.Assertions.assertThat;

class LoopTest {

    final Pipeline pipeline = new Pipeline(Set.of(MAINTAINER), MAINTAINER);
    /** The fake repository: items by number, replaced when a run changes them. */
    final Map<Integer, Item> items = new TreeMap<>();
    final List<String> runs = new ArrayList<>();

    List<Pipeline.Decision> plan() {
        return items.values().stream().map(pipeline::decide).toList();
    }

    @Test
    void runsEveryActionableStageInPipelineOrderUntilOnlyHumansOrCiAreLeft() {
        items.put(3, issue(3, "sdlc:ready"));
        items.put(45, pr(45, "sdlc:in-review"));
        items.put(7, issue(7, "sdlc:proposal-pending"));

        var report = Loop.drain(this::plan, d -> {
            runs.add(d.item().number() + " " + d.stage());
            var next = switch (d.stage()) {
                case "review" -> "sdlc:review-approved";
                case "implement" -> "sdlc:in-progress";
                default -> throw new IllegalStateException(d.stage());
            };
            items.put(d.item().number(), withState(d.item(), next));
            return next;
        });

        assertThat(runs).containsExactly("45 review", "3 implement");
        assertThat(report.ran()).extracting(r -> r.decision().stage() + " -> " + r.result())
                .containsExactly("review -> sdlc:review-approved", "implement -> sdlc:in-progress");
        assertThat(report.pending()).extracting(p -> p.item().number() + ": " + p.task()).containsExactly(
                "3: none: sdlc:in-progress",
                "7: review the proposal, then add sdlc:proposal-approved",
                "45: review and merge the PR");
    }

    @Test
    void anItemWhoseRunChangesNothingIsRunOnceAndReportedAsStuck() {
        items.put(3, issue(3, "sdlc:ready"));

        var report = Loop.drain(this::plan, d -> {
            runs.add(d.stage());
            return "done";
        });

        assertThat(runs).containsExactly("implement");
        assertThat(report.pending()).singleElement().extracting(Loop.Pending::task).asString()
                .contains("implement ran without changing its state");
    }

    /** The maintainer approves the proposal while the loop runs, and applying it sends the issue back to triage. */
    @Test
    void anItemThatComesBackToAnEarlierStateAfterAnotherStageRunsAgain() {
        var triage = new Pipeline.Decision(issue(3, "sdlc:needs-triage"), "triage", "admitted by a maintainer");
        var apply = new Pipeline.Decision(issue(3, "sdlc:proposal-pending"), "apply-proposal", "approved");
        var ready = new Pipeline.Decision(issue(3, "sdlc:ready"), null, "waiting for #4 to be done");
        var steps = List.of(triage, apply, triage, ready);

        var report = Loop.drain(() -> List.of(steps.get(runs.size())), d -> {
            runs.add(d.stage());
            return "done";
        });

        assertThat(runs).containsExactly("triage", "apply-proposal", "triage");
        assertThat(report.pending()).singleElement().extracting(Loop.Pending::task).asString()
                .isEqualTo("none: waiting for #4 to be done");
    }

    @Test
    void aFailingRunIsReportedAndNotRetried() {
        items.put(3, issue(3, "sdlc:ready"));

        var report = Loop.drain(this::plan, d -> {
            runs.add(d.stage());
            throw new Shell.Failed("gh: rate limited");
        });

        assertThat(runs).containsExactly("implement");
        assertThat(report.ran()).singleElement().extracting(Loop.Ran::result).asString().contains("gh: rate limited");
    }

    @Test
    void aStageMayRunAgainOnceItsCounterMoved() {
        items.put(45, pr(45, "sdlc:ci-failed"));

        Loop.drain(this::plan, d -> {
            runs.add(d.stage());
            var item = d.item();
            if (d.stage().equals("ci-fix")) {
                var counters = new TreeMap<>(Pipeline.counters(item));
                counters.merge("ci-fix", 1, Integer::sum);
                // CI fails again straight away: back to ci-failed with one more attempt counted.
                items.put(45, new Item(45, true, true, false, "A PR", "sdlc/12-thing", item.labels(), List.of(),
                        List.of(new Comment(2, BOT, Pipeline.countersBody(counters), T0)), Ci.FAILED, 10, Set.of()));
            } else {
                items.put(45, withState(item, "sdlc:needs-human"));
            }
            return "ok";
        });

        assertThat(runs).containsExactly("ci-fix", "ci-fix", "ci-fix", "escalate");
    }

    @Test
    void reportNamesEachItemWithItsLinkAndTheHumanTask() {
        var escalated = new Item(46, true, true, false, "Another PR", "sdlc/13-other", Set.of("sdlc:needs-human"),
                List.of(), List.of(new Comment(9, BOT, "@" + MAINTAINER + " needs a human: CI-fix cap reached (3 attempts)", T0)),
                Ci.FAILED, 10, Set.of());
        items.put(46, escalated);
        items.put(8, issue(8, "sdlc:needs-triage"));

        var report = Loop.drain(this::plan, d -> {
            items.put(8, withState(d.item(), "sdlc:proposal-pending"));
            return "sdlc:proposal-pending";
        });

        assertThat(report.format("https://github.com/acme-insurance/acme-insurance")).contains(
                "#8      triage           -> sdlc:proposal-pending",
                "https://github.com/acme-insurance/acme-insurance/issues/8  review the proposal",
                "https://github.com/acme-insurance/acme-insurance/pull/46  decide: CI-fix cap reached (3 attempts)");
    }

    @Test
    void reportsNothingDoneWhenNothingIsActionable() {
        var report = Loop.drain(List::of, d -> {
            throw new AssertionError("nothing to run");
        });
        assertThat(report.format("https://x")).contains("Nothing was run.", "Nothing pending.");
    }

    @Test
    void withParallelismTwoTwoItemsRunAtTheSameTimeAndAnItemNeverRunsTwiceAtOnce() throws Exception {
        items.put(3, issue(3, "sdlc:ready"));
        items.put(45, pr(45, "sdlc:in-review"));
        items.put(46, pr(46, "sdlc:in-review"));
        var bothStarted = new java.util.concurrent.CountDownLatch(2);
        var running = java.util.concurrent.ConcurrentHashMap.<Integer>newKeySet();
        var overlap = new java.util.concurrent.atomic.AtomicInteger();
        var maxAtOnce = new java.util.concurrent.atomic.AtomicInteger();

        var report = Loop.drain(() -> {
            synchronized (items) {
                return plan();
            }
        }, d -> {
            int number = d.item().number();
            if (!running.add(number)) {
                overlap.incrementAndGet();
            }
            maxAtOnce.accumulateAndGet(running.size(), Math::max);
            bothStarted.countDown();
            try {
                // Only true when a second run started while this one was in flight.
                bothStarted.await(5, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            var next = d.stage().equals("review") ? "sdlc:review-approved" : "sdlc:in-progress";
            synchronized (items) {
                items.put(number, withState(d.item(), next));
            }
            running.remove(number);
            return next;
        }, 2);

        assertThat(maxAtOnce.get()).isEqualTo(2);
        assertThat(overlap.get()).isZero();
        assertThat(report.ran()).extracting(r -> r.decision().item().number()).containsExactlyInAnyOrder(3, 45, 46);
    }

    @Test
    void withParallelismOneRunsAreSequential() {
        items.put(3, issue(3, "sdlc:ready"));
        items.put(45, pr(45, "sdlc:in-review"));
        var running = new java.util.concurrent.atomic.AtomicInteger();
        var maxAtOnce = new java.util.concurrent.atomic.AtomicInteger();

        Loop.drain(this::plan, d -> {
            maxAtOnce.accumulateAndGet(running.incrementAndGet(), Math::max);
            items.put(d.item().number(), withState(d.item(), "sdlc:needs-human"));
            running.decrementAndGet();
            return "ok";
        }, 1);

        assertThat(maxAtOnce.get()).isEqualTo(1);
    }

    static Item issue(int number, String state) {
        return new Item(number, false, true, false, "Issue " + number, "", Set.of(state), List.of(admitted()),
                proposalFor(state, List.of()), Ci.PENDING, 0, Set.of());
    }

    /** A proposal-pending issue carries the proposal that triage posted with the label. */
    private static List<Comment> proposalFor(String state, List<Comment> comments) {
        if (!state.equals(Pipeline.PROPOSAL_PENDING)) {
            return comments;
        }
        var all = new ArrayList<>(comments);
        all.add(new Comment(1, "bot", Pipeline.PROPOSAL_MARKER + "x -->\n**Triage: too-big**", PipelineTest.T0.plusSeconds(60)));
        return all;
    }

    static Item pr(int number, String state) {
        return new Item(number, true, true, false, "PR " + number, "sdlc/12-thing", Set.of(state), List.of(), List.of(),
                Ci.PASSED, 10, Set.of());
    }

    static Item withState(Item item, String state) {
        return new Item(item.number(), item.pr(), item.open(), item.merged(), item.title(), item.branch(), Set.of(state),
                item.events(), proposalFor(state, item.comments()), state.equals("sdlc:in-progress") ? Ci.PENDING : item.ci(),
                item.functionalLines(), item.openDependencies());
    }
}
