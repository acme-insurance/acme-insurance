package org.acme.sdlc;

import tools.jackson.databind.JsonNode;
import org.acme.sdlc.Item.Ci;
import org.acme.sdlc.Item.Comment;
import org.acme.sdlc.Item.LabelEvent;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PipelineTest {

    static final String MAINTAINER = "wintermute-mind";
    static final String BOT = "Neuromancer-Mind";
    static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");

    final Pipeline pipeline = new Pipeline(Set.of(MAINTAINER), MAINTAINER);

    // --- entry gate and human-only labels

    @Test
    void picksUpAnIssueAdmittedByAMaintainer() {
        var item = issue(Set.of("sdlc:needs-triage"), List.of(added("sdlc:needs-triage", MAINTAINER, 0)), List.of());
        assertThat(pipeline.decide(item).stage()).isEqualTo("triage");
        assertThat(pipeline.invalidHumanLabels(item)).isEmpty();
    }

    @Test
    void ignoresNeedsTriageAddedByTheBotAndFlagsItForRemoval() {
        var item = issue(Set.of("sdlc:needs-triage"), List.of(added("sdlc:needs-triage", BOT, 0)), List.of());
        var decision = pipeline.decide(item);
        assertThat(decision.stage()).isNull();
        assertThat(decision.reason()).contains("not admitted");
        assertThat(pipeline.invalidHumanLabels(item)).containsExactly("sdlc:needs-triage");
    }

    @Test
    void needsTriageReAddedByTheBotAfterAMaintainerAdmittedTheIssueStillCounts() {
        var item = issue(Set.of("sdlc:needs-triage"),
                List.of(added("sdlc:needs-triage", MAINTAINER, 0), added("sdlc:needs-triage", BOT, 5)), List.of());
        assertThat(pipeline.decide(item).stage()).isEqualTo("triage");
        assertThat(pipeline.invalidHumanLabels(item)).isEmpty();
    }

    @Test
    void approvalAddedByTheBotDoesNotCount() {
        var proposal = proposalComment(1);
        var item = issue(Set.of("sdlc:proposal-pending", "sdlc:proposal-approved"),
                List.of(admitted(), added("sdlc:proposal-approved", BOT, 2)), List.of(proposal));
        assertThat(pipeline.decide(item).stage()).isNull();
        assertThat(pipeline.invalidHumanLabels(item)).containsExactly("sdlc:proposal-approved");
    }

    @Test
    void archChangeAddedByTheBotIsInvalid() {
        var item = mergedPr(Set.of("sdlc:review-approved", "sdlc:arch-change"),
                List.of(added("sdlc:arch-change", BOT, 1)), List.of(countersComment(Map.of("followups", 1))));
        assertThat(pipeline.invalidHumanLabels(item)).containsExactly("sdlc:arch-change");
        assertThat(pipeline.decide(item).stage()).isNull();
    }

    @Test
    void skipsPausedItems() {
        var item = issue(Set.of("sdlc:needs-triage", "sdlc:paused"), List.of(admitted()), List.of());
        assertThat(pipeline.decide(item).reason()).isEqualTo("paused");
        assertThat(pipeline.decide(item).stage()).isNull();
    }

    // --- approval goes with a version

    @Test
    void appliesAProposalApprovedByAMaintainer() {
        var item = issue(Set.of("sdlc:proposal-pending", "sdlc:proposal-approved"),
                List.of(admitted(), added("sdlc:proposal-approved", MAINTAINER, 2)), List.of(proposalComment(1)));
        assertThat(pipeline.decide(item).stage()).isEqualTo("apply-proposal");
    }

    @Test
    void approvalOfAnEditedProposalDoesNotCount() {
        var original = proposalComment(1);
        var edited = new Comment(original.id(), original.author(), original.body() + "\nOne more criterion.", original.createdAt());
        var item = issue(Set.of("sdlc:proposal-pending", "sdlc:proposal-approved"),
                List.of(admitted(), added("sdlc:proposal-approved", MAINTAINER, 2)), List.of(edited));
        var decision = pipeline.decide(item);
        assertThat(decision.stage()).isNull();
        assertThat(decision.reason()).contains("edited");
    }

    @Test
    void tickingBoxesAndFillingOtherKeepsTheApproval() {
        var original = questionsComment(1);
        var body = original.body()
                .replace("- [ ] Option A (recommended)", "- [x] Option A (recommended)")
                .replace("- [ ] Other: (write the decision here)", "- [X] Other: use package org.acme.claims.policy")
                .replace("\n", "\r\n");
        var answered = new Comment(original.id(), original.author(), body, original.createdAt());
        var item = issue(Set.of("sdlc:proposal-pending", "sdlc:proposal-approved"),
                List.of(admitted(), added("sdlc:proposal-approved", MAINTAINER, 2)), List.of(answered));
        assertThat(pipeline.decide(item).stage()).isEqualTo("apply-proposal");
    }

    @Test
    void editingAnOptionVoidsTheApproval() {
        var original = questionsComment(1);
        var body = original.body().replace("- [ ] Option B", "- [x] Option C");
        var edited = new Comment(original.id(), original.author(), body, original.createdAt());
        var item = issue(Set.of("sdlc:proposal-pending", "sdlc:proposal-approved"),
                List.of(admitted(), added("sdlc:proposal-approved", MAINTAINER, 2)), List.of(edited));
        assertThat(pipeline.decide(item).reason()).contains("edited");
    }

    @Test
    void approvalGivenBeforeTheCurrentProposalDoesNotCount() {
        var item = issue(Set.of("sdlc:proposal-pending", "sdlc:proposal-approved"),
                List.of(admitted(), added("sdlc:proposal-approved", MAINTAINER, 1)), List.of(proposalComment(2)));
        assertThat(pipeline.decide(item).reason()).contains("before");
    }

    @Test
    void waitsForApproval() {
        var item = issue(Set.of("sdlc:proposal-pending"), List.of(admitted()), List.of(proposalComment(1)));
        assertThat(pipeline.decide(item).stage()).isNull();
        assertThat(pipeline.decide(item).reason()).contains("waiting");
    }

    @Test
    void triagesAgainWhenTheProposalWasNeverPosted() {
        var item = issue(Set.of("sdlc:proposal-pending", "sdlc:triage/too-big"), List.of(admitted()), List.of());
        var decision = pipeline.decide(item);
        assertThat(decision.stage()).isEqualTo("triage");
        assertThat(decision.reason()).contains("no proposal");
    }

    @Test
    void triagesAgainWhenTheOnlyProposalPredatesTheLastTriage() {
        // apply-proposal sent the issue back to triage, which moved the labels but failed to post its new proposal.
        var item = issue(Set.of("sdlc:proposal-pending", "sdlc:triage/too-big"),
                List.of(admitted(), added("sdlc:needs-triage", BOT, 5)), List.of(proposalComment(1)));
        assertThat(pipeline.decide(item).stage()).isEqualTo("triage");
    }

    @Test
    void triagesAgainWhenApprovedButNoProposalWasPosted() {
        var item = issue(Set.of("sdlc:proposal-pending", "sdlc:proposal-approved"),
                List.of(admitted(), added("sdlc:proposal-approved", MAINTAINER, 2)), List.of());
        assertThat(pipeline.decide(item).stage()).isEqualTo("triage");
    }

    // --- PR routing, caps and size

    @Test
    void routesCiResults() {
        assertThat(pipeline.decide(pr("sdlc:in-progress", Ci.PENDING, 10, List.of())).stage()).isNull();
        assertThat(pipeline.decide(pr("sdlc:in-progress", Ci.FAILED, 10, List.of())).stage()).isEqualTo("ci");
        assertThat(pipeline.decide(pr("sdlc:in-progress", Ci.PASSED, 10, List.of())).stage()).isEqualTo("ci");

        assertThat(pipeline.after(pr("sdlc:in-progress", Ci.FAILED, 10, List.of()), "ci", null).getFirst().state())
                .isEqualTo("sdlc:ci-failed");
        assertThat(pipeline.after(pr("sdlc:in-progress", Ci.PASSED, 10, List.of()), "ci", null).getFirst().state())
                .isEqualTo("sdlc:in-review");
    }

    @Test
    void escalatesWhenTheCiFixCapIsReached() {
        assertThat(pipeline.decide(pr("sdlc:ci-failed", Ci.FAILED, 10, List.of(countersComment(Map.of("ci-fix", 2))))).stage())
                .isEqualTo("ci-fix");
        assertThat(pipeline.decide(pr("sdlc:ci-failed", Ci.FAILED, 10, List.of(countersComment(Map.of("ci-fix", 3))))).stage())
                .isEqualTo("escalate");
    }

    @Test
    void escalatesWhenTheReviewRoundCapIsReached() {
        assertThat(pipeline.decide(pr("sdlc:changes-requested", Ci.PASSED, 10, List.of(countersComment(Map.of("rework", 2))))).stage())
                .isEqualTo("rework");
        assertThat(pipeline.decide(pr("sdlc:changes-requested", Ci.PASSED, 10, List.of(countersComment(Map.of("rework", 3))))).stage())
                .isEqualTo("escalate");
    }

    @Test
    void escalatesATooBigDiffInsteadOfReviewingIt() {
        assertThat(pipeline.decide(pr("sdlc:in-review", Ci.PASSED, 500, List.of())).stage()).isEqualTo("review");
        assertThat(pipeline.decide(pr("sdlc:in-review", Ci.PASSED, 501, List.of())).stage()).isEqualTo("escalate");
    }

    @Test
    void countsOnlyFunctionalLines() {
        assertThat(Pipeline.functionalLines(Map.of(
                "acme-claims/src/main/java/Foo.java", 100,
                "acme-claims/src/test/java/FooTest.java", 900,
                "README.md", 50,
                "wiki/spec/architecture.md", 50,
                "acme-claims/target/generated-sources/Bar.java", 300))).isEqualTo(100);
    }

    @Test
    void runsFollowUpsThenDocUpdateOnceAfterMerge() {
        var archChange = List.of(added("sdlc:arch-change", MAINTAINER, 1));
        var labels = Set.of("sdlc:review-approved", "sdlc:arch-change");
        assertThat(pipeline.decide(mergedPr(labels, archChange, List.of())).stage()).isEqualTo("followups");
        assertThat(pipeline.decide(mergedPr(labels, archChange, List.of(countersComment(Map.of("followups", 1))))).stage())
                .isEqualTo("doc-update");
        assertThat(pipeline.decide(mergedPr(labels, archChange,
                List.of(countersComment(Map.of("followups", 1, "doc-update", 1))))).stage()).isNull();
    }

    @Test
    void aMergedPrIsFinishedOnceItsFollowupsRan() {
        var labels = Set.of("sdlc:review-approved");
        assertThat(pipeline.decide(mergedPr(labels, List.of(), List.of())).finished()).isFalse();
        assertThat(pipeline.decide(mergedPr(labels, List.of(), List.of(countersComment(Map.of("followups", 1))))).finished()).isTrue();
        assertThat(pipeline.decide(issue(Set.of("sdlc:needs-human"), List.of(admitted()), List.of())).finished()).isFalse();
    }

    @Test
    void countersRoundTrip() {
        var body = Pipeline.countersBody(Map.of("ci-fix", 2, "rework", 1));
        assertThat(body).startsWith("<!-- sdlc:counters");
        assertThat(Pipeline.counters(body)).containsExactlyInAnyOrderEntriesOf(Map.of("ci-fix", 2, "rework", 1));
    }

    @Test
    void countersCommentShowsTextOutsideTheMarker() {
        var body = Pipeline.countersBody(Map.of("ci-fix", 2, "rework", 1));
        var visible = body.substring(body.indexOf("-->") + 3).trim();
        assertThat(visible).isEqualTo("_sdlc bookkeeping, edited by the orchestrator: ci-fix 2/3, rework 1/3._");
    }

    @Test
    void countersReadOnlyTheMarker() {
        assertThat(Pipeline.counters("<!-- sdlc:counters rework=1 -->\nrework=9 ci-fix=4"))
                .containsExactlyInAnyOrderEntriesOf(Map.of("rework", 1));
    }

    @Test
    void countersStillReadTheOldMarkerOnlyBody() {
        assertThat(Pipeline.counters("<!-- sdlc:counters followups=1 rework=2 -->"))
                .containsExactlyInAnyOrderEntriesOf(Map.of("followups", 1, "rework", 2));
    }

    @Test
    void classifiesTheStatusCheckRollup() {
        assertThat(Pipeline.ci(json("[]"))).isEqualTo(Ci.PENDING);
        assertThat(Pipeline.ci(json("""
                [{"status":"COMPLETED","conclusion":"SUCCESS"},{"state":"SUCCESS"},{"status":"COMPLETED","conclusion":"SKIPPED"}]
                """))).isEqualTo(Ci.PASSED);
        assertThat(Pipeline.ci(json("""
                [{"status":"COMPLETED","conclusion":"SUCCESS"},{"status":"IN_PROGRESS","conclusion":""}]
                """))).isEqualTo(Ci.PENDING);
        assertThat(Pipeline.ci(json("""
                [{"status":"IN_PROGRESS","conclusion":""},{"status":"COMPLETED","conclusion":"FAILURE"}]
                """))).isEqualTo(Ci.FAILED);
        assertThat(Pipeline.ci(json("[{\"state\":\"ERROR\"}]"))).isEqualTo(Ci.FAILED);
    }

    // --- stage outputs

    @Test
    void triageReadyMovesToReadyAndClearsThePreviousStateAndVerdict() {
        var item = issue(Set.of("sdlc:needs-triage", "sdlc:triage/ambiguous"), List.of(admitted()), List.of());
        var outcome = pipeline.after(item, "triage", json("""
                {"stage":"triage","issue":12,"verdict":"ready","reasons":[],"proposal":{"kind":"none","body":""},"conflicts":[]}
                """)).getFirst();
        assertThat(outcome.state()).isEqualTo("sdlc:ready");
        assertThat(outcome.remove()).containsExactlyInAnyOrder("sdlc:needs-triage", "sdlc:triage/ambiguous");
        assertThat(outcome.comments()).isEmpty();
    }

    @Test
    void triageProposalPostsAVersionedProposalThatCanBeApproved() {
        var item = issue(Set.of("sdlc:needs-triage"), List.of(admitted()), List.of());
        var outcome = pipeline.after(item, "triage", json("""
                {"stage":"triage","issue":12,"verdict":"too-big","reasons":["Five modules touched"],
                 "proposal":{"kind":"split","body":["Part one","Part two"]},"conflicts":[]}
                """)).getFirst();
        assertThat(outcome.state()).isEqualTo("sdlc:proposal-pending");
        assertThat(outcome.add()).containsExactly("sdlc:triage/too-big");
        assertThat(outcome.comments()).singleElement().asString()
                .startsWith("<!-- sdlc:proposal sha=").contains("Five modules touched", "Part one", "Part two");

        // The posted comment, approved afterwards by a maintainer, makes apply-proposal eligible.
        var posted = new Comment(1, BOT, outcome.comments().getFirst(), T0.plusSeconds(10));
        var approved = issue(Set.of("sdlc:proposal-pending", "sdlc:proposal-approved"),
                List.of(admitted(), added("sdlc:proposal-approved", MAINTAINER, 20)), List.of(posted));
        assertThat(pipeline.decide(approved).stage()).isEqualTo("apply-proposal");
    }

    @Test
    void triageArchitectureConflictGoesToAHumanAndNotifies() {
        var item = issue(Set.of("sdlc:needs-triage"), List.of(admitted()), List.of());
        var outcome = pipeline.after(item, "triage", json("""
                {"stage":"triage","issue":12,"verdict":"conflicts-architecture","reasons":["Uses Mutiny"],
                 "proposal":{"kind":"none","body":""},
                 "conflicts":[{"doc":"wiki/spec/adr/0002-virtual-threads-instead-of-mutiny.md","why":"Reactive pipelines"}]}
                """)).getFirst();
        assertThat(outcome.state()).isEqualTo("sdlc:needs-human");
        assertThat(outcome.add()).containsExactly("sdlc:triage/conflicts-architecture");
        assertThat(outcome.comments()).singleElement().asString()
                .contains("@" + MAINTAINER, "0002-virtual-threads-instead-of-mutiny.md");
    }

    @Test
    void applyProposalSendsTheIssueBackToTriage() {
        var item = issue(Set.of("sdlc:proposal-pending", "sdlc:proposal-approved", "sdlc:triage/too-big"),
                List.of(admitted()), List.of());
        var outcome = pipeline.after(item, "apply-proposal", json("{\"stage\":\"apply-proposal\",\"issue\":12}")).getFirst();
        assertThat(outcome.state()).isEqualTo("sdlc:needs-triage");
        assertThat(outcome.remove()).containsExactlyInAnyOrder("sdlc:proposal-pending", "sdlc:proposal-approved", "sdlc:triage/too-big");
    }

    @Test
    void applyingASplitTakesTheParentOutOfThePipeline() {
        var item = issue(Set.of("sdlc:proposal-pending", "sdlc:proposal-approved", "sdlc:triage/too-big", "sdlc:agent-proposed"),
                List.of(admitted()), List.of(splitComment(1)));
        var outcome = pipeline.after(item, "apply-proposal",
                json("{\"stage\":\"apply-proposal\",\"issue\":12,\"issues\":[178,179]}")).getFirst();
        assertThat(outcome.state()).isNull();
        assertThat(outcome.add()).isEmpty();
        assertThat(outcome.remove()).containsExactlyInAnyOrder("sdlc:proposal-pending", "sdlc:proposal-approved", "sdlc:triage/too-big");

        var parent = issue(Set.of("sdlc:agent-proposed"), List.of(admitted()), List.of(splitComment(1)));
        assertThat(pipeline.decide(parent).stage()).isNull();
    }

    @Test
    void aSplitThatCreatedNoSubIssueFails() {
        var item = issue(Set.of("sdlc:proposal-pending", "sdlc:proposal-approved"), List.of(admitted()), List.of(splitComment(1)));
        assertThatThrownBy(() -> pipeline.after(item, "apply-proposal", json("{\"stage\":\"apply-proposal\",\"issue\":12}")))
                .isInstanceOf(Pipeline.BadOutput.class).hasMessageContaining("no sub-issues");
    }

    // --- dependencies

    @Test
    void aReadyIssueWaitsForItsOpenDependencies() {
        var item = new Item(160, false, true, false, "An issue", "", Set.of("sdlc:ready"), List.of(admitted()), List.of(),
                Ci.PENDING, 0, Set.of(159, 158));
        assertThat(pipeline.decide(item).stage()).isNull();
        assertThat(pipeline.decide(item).reason()).isEqualTo("waiting for #158, #159 to be done");
    }

    @Test
    void readsTheDependsOnSectionOnly() {
        assertThat(Pipeline.dependencies("""
                ### Context

                Follows #130.

                ### Depends on

                #157, #178 (configuration).
                - #185

                <!-- TASK:DATA #999 -->
                """)).containsExactly(157, 178, 185);
        assertThat(Pipeline.dependencies("### Depends on\r\n\r\n#159\r\n\r\n### Notes\r\n\r\nSee #1.")).containsExactly(159);
    }

    @Test
    void readsADependsOnLine() {
        assertThat(Pipeline.dependencies("Some text about #3.\n\nDepends on: #12\n\nSee #4.")).containsExactly(12);
        assertThat(Pipeline.dependencies("### Depends on\n\nNone")).isEmpty();
        assertThat(Pipeline.dependencies("No such section, only #7.")).isEmpty();
    }

    @Test
    void implementMovesTheIssueAndItsNewPrToInProgress() {
        var item = issue(Set.of("sdlc:ready"), List.of(admitted()), List.of());
        var outcomes = pipeline.after(item, "implement", json("{\"stage\":\"implement\",\"issue\":12,\"pr\":45}"));
        assertThat(outcomes).extracting(Pipeline.Outcome::number, Pipeline.Outcome::state)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(12, "sdlc:in-progress"),
                        org.assertj.core.groups.Tuple.tuple(45, "sdlc:in-progress"));
    }

    @Test
    void blockedImplementationReportsWhy() {
        var item = issue(Set.of("sdlc:ready"), List.of(admitted()), List.of());
        assertThatThrownBy(() -> pipeline.after(item, "implement",
                json("{\"stage\":\"implement\",\"issue\":12,\"blocked\":\"AC3 contradicts ADR 0002\"}")))
                .hasMessageContaining("blocked: AC3 contradicts ADR 0002");
    }

    @Test
    void followupIssuesAreMarkedAgentProposed() {
        var item = mergedPr(Set.of("sdlc:review-approved"), List.of(), List.of());
        var outcomes = pipeline.after(item, "followups", json("{\"stage\":\"followups\",\"pr\":45,\"issues\":[101,102]}"));
        assertThat(outcomes).extracting(Pipeline.Outcome::number, Pipeline.Outcome::pr, Pipeline.Outcome::state, Pipeline.Outcome::add)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(45, true, null, Set.of()),
                        org.assertj.core.groups.Tuple.tuple(12, false, null, Set.of()),
                        org.assertj.core.groups.Tuple.tuple(101, false, null, Set.of("sdlc:agent-proposed")),
                        org.assertj.core.groups.Tuple.tuple(102, false, null, Set.of("sdlc:agent-proposed")));
    }

    @Test
    void followupsClearTheStateLabelsOfThePrAndItsIssue() {
        var item = mergedPr(Set.of("sdlc:review-approved", "sdlc:arch-change"), List.of(), List.of());
        assertThat(pipeline.after(item, "followups", json("{\"stage\":\"followups\",\"pr\":45,\"issues\":[]}")))
                .extracting(Pipeline.Outcome::number, Pipeline.Outcome::pr, Pipeline.Outcome::state, Pipeline.Outcome::remove)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(45, true, null, Set.of("sdlc:review-approved")),
                        org.assertj.core.groups.Tuple.tuple(12, false, null, Set.of("sdlc:in-progress")));
    }

    @Test
    void reviewApprovalNotifies() {
        var item = pr("sdlc:in-review", Ci.PASSED, 10, List.of());
        var outcome = pipeline.after(item, "review", json("""
                {"stage":"review","pr":45,"verdict":"approve","criteria":[{"id":"AC1","met":true,"evidence":"FooTest"}],
                 "comments":[{"path":"Foo.java","line":3,"blocking":false,"body":"Nit"}],"tests_first":true}
                """)).getFirst();
        assertThat(outcome.state()).isEqualTo("sdlc:review-approved");
        assertThat(outcome.comments()).singleElement().asString().contains("@" + MAINTAINER, "Nit", "`Foo.java:3`");
    }

    @Test
    void reviewApprovalWithoutCriteriaBecomesChangesRequested() {
        var item = pr("sdlc:in-review", Ci.PASSED, 10, List.of());
        var outcome = pipeline.after(item, "review", json("""
                {"stage":"review","pr":45,"verdict":"approve","criteria":[],"comments":[],"tests_first":true}
                """)).getFirst();
        assertThat(outcome.state()).isEqualTo("sdlc:changes-requested");
        assertThat(outcome.comments()).singleElement().asString().contains("no acceptance criteria");
    }

    @Test
    void reviewApprovalWithABlockingCommentBecomesChangesRequested() {
        var item = pr("sdlc:in-review", Ci.PASSED, 10, List.of());
        var outcome = pipeline.after(item, "review", json("""
                {"stage":"review","pr":45,"verdict":"approve","criteria":[],
                 "comments":[{"path":"Foo.java","line":3,"blocking":true,"body":"Blocks the event loop"}],"tests_first":true}
                """)).getFirst();
        assertThat(outcome.state()).isEqualTo("sdlc:changes-requested");
        assertThat(outcome.comments().getFirst()).doesNotContain("@" + MAINTAINER);
    }

    @Test
    void reviewCommentListsTheFocusPoints() {
        var item = pr("sdlc:in-review", Ci.PASSED, 10, List.of());
        var outcome = pipeline.after(item, "review", json("""
                {"stage":"review","pr":45,"verdict":"approve","criteria":[{"id":"AC1","met":true,"evidence":"FooTest"}],
                 "focus":[{"group":"Threading","status":"checked","evidence":"Foo runs on a virtual thread"},
                          {"group":"Messaging","status":"n/a","evidence":"no channel touched"}],
                 "comments":[],"tests_first":true}
                """)).getFirst();
        assertThat(outcome.state()).isEqualTo("sdlc:review-approved");
        assertThat(outcome.comments()).singleElement().asString()
                .contains("- Threading: checked, Foo runs on a virtual thread", "- Messaging: n/a, no channel touched");
    }

    @Test
    void reviewCommentSaysWhenNoFocusPointIsReported() {
        var item = pr("sdlc:in-review", Ci.PASSED, 10, List.of());
        assertThat(pipeline.after(item, "review", json(APPROVAL)).getFirst().comments()).singleElement().asString()
                .contains("The review reported no focus points.");
    }

    private static final String APPROVAL = """
            {"stage":"review","pr":45,"verdict":"approve","criteria":[{"id":"AC1","met":true,"evidence":"FooTest"}],
             "comments":[],"tests_first":true}
            """;

    @Test
    void reviewApprovalWithoutReadingTheRulesIsBadOutput() {
        var item = pr("sdlc:in-review", Ci.PASSED, 10, List.of());
        var approved = pipeline.after(item, "review", json(APPROVAL));
        assertThatThrownBy(() -> Pipeline.checkRulesRead(approved, false)).isInstanceOf(Pipeline.BadOutput.class)
                .hasMessageContaining(Pipeline.REVIEW_RULES);
        assertThatCode(() -> Pipeline.checkRulesRead(approved, true)).doesNotThrowAnyException();
    }

    @Test
    void requestedChangesStandWithoutReadingTheRules() {
        var item = pr("sdlc:in-review", Ci.PASSED, 10, List.of());
        var changes = pipeline.after(item, "review", json(APPROVAL.replace("approve", "changes")));
        assertThatCode(() -> Pipeline.checkRulesRead(changes, false)).doesNotThrowAnyException();
    }

    @Test
    void reworkAndCiFixGoBackToCi() {
        var item = pr("sdlc:changes-requested", Ci.PASSED, 10, List.of());
        assertThat(pipeline.after(item, "rework", json("{\"stage\":\"rework\",\"pr\":45}")).getFirst().state())
                .isEqualTo("sdlc:in-progress");
    }

    @Test
    void blockedCiFixReportsWhyInsteadOfGoingBackToCi() {
        var item = pr("sdlc:ci-failed", Ci.FAILED, 10, List.of());
        assertThatThrownBy(() -> pipeline.after(item, "ci-fix",
                json("{\"stage\":\"ci-fix\",\"pr\":45,\"blocked\":\"flaky test X\"}")))
                .isInstanceOf(Pipeline.BadOutput.class)
                .hasMessage("ci-fix: blocked: flaky test X");
        assertThat(pipeline.after(item, "ci-fix", json("{\"stage\":\"ci-fix\",\"pr\":45,\"cause\":\"wrong mapping\"}"))
                .getFirst().state())
                .isEqualTo("sdlc:in-progress");
    }

    @Test
    void rejectsBadOutput() {
        var item = issue(Set.of("sdlc:needs-triage"), List.of(admitted()), List.of());
        assertThatThrownBy(() -> pipeline.after(item, "triage", null)).isInstanceOf(Pipeline.BadOutput.class);
        assertThatThrownBy(() -> pipeline.after(item, "triage", json("{\"stage\":\"review\",\"issue\":12}")))
                .isInstanceOf(Pipeline.BadOutput.class);
        assertThatThrownBy(() -> pipeline.after(item, "triage", json("{\"stage\":\"triage\",\"issue\":13,\"verdict\":\"ready\"}")))
                .isInstanceOf(Pipeline.BadOutput.class);
        assertThatThrownBy(() -> pipeline.after(item, "triage", json("{\"stage\":\"triage\",\"issue\":12,\"verdict\":\"maybe\"}")))
                .isInstanceOf(Pipeline.BadOutput.class);
        assertThatThrownBy(() -> pipeline.after(item, "triage", json("""
                {"stage":"triage","issue":12,"verdict":"ambiguous","reasons":[],"proposal":{"kind":"rewrite","body":""}}
                """))).isInstanceOf(Pipeline.BadOutput.class);
    }

    @Test
    void escalationSetsNeedsHumanAndNotifies() {
        var outcome = pipeline.escalate(pr("sdlc:ci-failed", Ci.FAILED, 10, List.of()), "CI-fix cap reached");
        assertThat(outcome.state()).isEqualTo("sdlc:needs-human");
        assertThat(outcome.remove()).containsExactly("sdlc:ci-failed");
        assertThat(outcome.comments()).singleElement().asString().contains("@" + MAINTAINER, "CI-fix cap reached");
    }

    // --- fixtures

    static LabelEvent added(String label, String actor, int minutes) {
        return new LabelEvent(label, actor, T0.plusSeconds(60L * minutes));
    }

    static LabelEvent admitted() {
        return added("sdlc:needs-triage", MAINTAINER, 0);
    }

    static Item issue(Set<String> labels, List<LabelEvent> events, List<Comment> comments) {
        return new Item(12, false, true, false, "An issue", "", labels, events, comments, Ci.PENDING, 0, Set.of());
    }

    static Item pr(String state, Ci ci, int lines, List<Comment> comments) {
        return new Item(45, true, true, false, "A PR", "sdlc/12-thing", Set.of(state), List.of(), comments, ci, lines, Set.of());
    }

    static Item mergedPr(Set<String> labels, List<LabelEvent> events, List<Comment> comments) {
        return new Item(45, true, false, true, "A PR", "sdlc/12-thing", labels, events, comments, Ci.PASSED, 10, Set.of());
    }

    /** A proposal comment as triage posts it, created at T0 + minutes. */
    Comment questionsComment(int minutes) {
        var item = issue(Set.of("sdlc:needs-triage"), List.of(admitted()), List.of());
        var body = pipeline.after(item, "triage", json("""
                {"stage":"triage","issue":12,"verdict":"ambiguous","reasons":["Two readings"],
                 "proposal":{"kind":"questions","body":"#### Ambiguity 1\\n\\nWhich module?\\n\\n- [ ] Option A (recommended)\\n- [ ] Option B\\n- [ ] Other: (write the decision here)"}}
                """)).getFirst().comments().getFirst();
        return new Comment(1, BOT, body, T0.plusSeconds(60L * minutes));
    }

    Comment proposalComment(int minutes) {
        var item = issue(Set.of("sdlc:needs-triage"), List.of(admitted()), List.of());
        var body = pipeline.after(item, "triage", json("""
                {"stage":"triage","issue":12,"verdict":"ambiguous","reasons":["Two readings"],
                 "proposal":{"kind":"rewrite","body":"Clearer text"}}
                """)).getFirst().comments().getFirst();
        return new Comment(1, BOT, body, T0.plusSeconds(60L * minutes));
    }

    Comment splitComment(int minutes) {
        var item = issue(Set.of("sdlc:needs-triage"), List.of(admitted()), List.of());
        var body = pipeline.after(item, "triage", json("""
                {"stage":"triage","issue":12,"verdict":"too-big","reasons":["Two features"],
                 "proposal":{"kind":"split","body":["First","Second"]}}
                """)).getFirst().comments().getFirst();
        return new Comment(1, BOT, body, T0.plusSeconds(60L * minutes));
    }

    static Comment countersComment(Map<String, Integer> counters) {
        return new Comment(2, BOT, Pipeline.countersBody(counters), T0);
    }

    static JsonNode json(String text) {
        try {
            return Json.MAPPER.readTree(text);
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }
}
