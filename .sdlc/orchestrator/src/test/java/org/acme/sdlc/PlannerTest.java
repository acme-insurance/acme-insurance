package org.acme.sdlc;

import org.acme.sdlc.GitHub.Listed;
import org.acme.sdlc.Item.Ci;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.acme.sdlc.LoopTest.issue;
import static org.acme.sdlc.LoopTest.pr;
import static org.acme.sdlc.PipelineTest.MAINTAINER;
import static org.acme.sdlc.PipelineTest.countersComment;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlannerTest {

    final Pipeline pipeline = new Pipeline(Set.of(MAINTAINER), MAINTAINER);
    /** The fake repository: items and the updatedAt GitHub lists them with. */
    final Map<Integer, Item> items = new TreeMap<>();
    final Map<Integer, String> updatedAt = new TreeMap<>();
    final List<Integer> loads = Collections.synchronizedList(new ArrayList<>());

    List<Listed> list() {
        return items.values().stream().map(i -> new Listed(i.number(), i.pr(), i.merged(), i.title(), i.labels(),
                updatedAt.get(i.number()))).toList();
    }

    Item load(int number) {
        loads.add(number);
        return items.get(number);
    }

    Planner planner(Path file) {
        return new Planner(this::list, this::load, pipeline, new Planner.Finished(file));
    }

    void put(Item item, String at) {
        items.put(item.number(), item);
        updatedAt.put(item.number(), at);
    }

    static Item finishedPr(int number) {
        return new Item(number, true, false, true, "PR " + number, "sdlc/12-thing", Set.of(), List.of(),
                List.of(countersComment(Map.of("followups", 1))), Ci.PASSED, 10, Set.of());
    }

    @Test
    void decidesEveryListedItemInListOrder() {
        put(issue(3, "sdlc:ready"), "t1");
        put(pr(45, "sdlc:in-review"), "t1");

        var decisions = planner(null).plan();

        assertThat(decisions).extracting(d -> d.item().number() + " " + d.stage())
                .containsExactly("3 implement", "45 review");
    }

    @Test
    void reloadsOnlyChangedItemsAndOpenPrsOnTheNextPlan() {
        put(issue(3, "sdlc:ready"), "t1");
        put(issue(4, "sdlc:proposal-pending"), "t1");
        put(pr(45, "sdlc:in-review"), "t1");
        var planner = planner(null);
        planner.plan();
        loads.clear();

        put(LoopTest.withState(items.get(3), "sdlc:in-progress"), "t2");
        var decisions = planner.plan();

        // 4 is unchanged; 45 is an open PR, whose CI does not change updatedAt.
        assertThat(loads).containsExactlyInAnyOrder(3, 45);
        assertThat(decisions).extracting(d -> d.item().number() + " " + d.stage())
                .containsExactly("3 null", "4 null", "45 review");
    }

    @Test
    void reloadsAnUnchangedIssueWhileADependencyIsOpen() {
        // Closing the dependency does not change the updatedAt of the issue that waits for it.
        put(new Item(160, false, true, false, "Issue 160", "", Set.of("sdlc:ready"), List.of(PipelineTest.admitted()),
                List.of(), Ci.PENDING, 0, Set.of(159)), "t1");
        var planner = planner(null);
        assertThat(planner.plan()).extracting(Pipeline.Decision::stage).containsExactly((String) null);

        put(issue(160, "sdlc:ready"), "t1");

        assertThat(planner.plan()).extracting(Pipeline.Decision::stage).containsExactly("implement");
    }

    @Test
    void skipsFinishedMergedPrsInLaterRunsUntilTheyChange(@TempDir Path dir) {
        var file = dir.resolve("finished-prs.txt");
        put(finishedPr(30), "t1");
        put(issue(3, "sdlc:ready"), "t1");
        planner(file).plan();
        loads.clear();

        var decisions = planner(file).plan();
        assertThat(loads).containsExactly(3);
        assertThat(decisions).extracting(d -> d.item().number()).containsExactly(3);

        // A maintainer adds sdlc:arch-change after the merge: the PR is planned again.
        updatedAt.put(30, "t2");
        loads.clear();
        planner(file).plan();
        assertThat(loads).containsExactlyInAnyOrder(3, 30);
    }

    @Test
    void doesNotRememberAMergedPrWithFollowupsStillToRun(@TempDir Path dir) {
        var file = dir.resolve("finished-prs.txt");
        put(new Item(30, true, false, true, "PR 30", "sdlc/12-thing", Set.of(), List.of(), List.of(), Ci.PASSED, 10, Set.of()), "t1");
        planner(file).plan();
        loads.clear();

        var decisions = planner(file).plan();

        assertThat(loads).containsExactly(30);
        assertThat(decisions).extracting(Pipeline.Decision::stage).containsExactly("followups");
    }

    @Test
    void loadsAtMostParallelismItemsAtOnce() {
        for (int n = 1; n <= 40; n++) {
            put(issue(n, "sdlc:ready"), "t1");
        }
        var running = new AtomicInteger();
        var peak = new AtomicInteger();
        var seen = ConcurrentHashMap.<Integer>newKeySet();
        var planner = new Planner(this::list, n -> {
            peak.accumulateAndGet(running.incrementAndGet(), Math::max);
            try {
                Thread.sleep(5);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            seen.add(n);
            running.decrementAndGet();
            return items.get(n);
        }, pipeline, new Planner.Finished(null));

        var decisions = planner.plan();

        assertThat(decisions).hasSize(40);
        assertThat(seen).hasSize(40);
        assertThat(peak.get()).isBetween(2, Planner.PARALLELISM);
    }

    @Test
    void aFailedLoadFailsThePlan() {
        put(issue(3, "sdlc:ready"), "t1");
        var planner = new Planner(this::list, n -> {
            throw new Shell.Failed("gh api exited with 1");
        }, pipeline, new Planner.Finished(null));

        assertThatThrownBy(planner::plan).isInstanceOf(Shell.Failed.class).hasMessageContaining("gh api");
    }
}
