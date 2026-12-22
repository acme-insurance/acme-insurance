# AI SDLC

Issues and pull requests move through stages driven by `sdlc:` labels. Each stage is run by an agent.

The labels, and what each one means, are defined in [create-labels.sh](create-labels.sh). That script is the source of truth: run it to create or update the labels on the repository.

## Stages

| Stage | Runs on | Does | Ends in |
|-------|---------|------|---------|
| `sdlc-triage` | `sdlc:needs-triage` | Checks the issue against the [triage rubric](#triage-rubric); writes a proposal when it fails | `sdlc:ready`, `sdlc:proposal-pending`, or `sdlc:needs-human` (architecture conflict) |
| `sdlc-apply-proposal` | `sdlc:proposal-approved`, added by a maintainer | Rewrites the issue body or creates the sub-issues | `sdlc:needs-triage` again, so the result is re-checked; after a split, no state label: the parent only tracks its sub-issues |
| `sdlc-implement` | `sdlc:ready` | Explores, plans, pushes `sdlc/<n>-<slug>` with commit 1 = failing tests, commit 2 = code, opens the PR | `sdlc:in-progress`, then `sdlc:in-review` or `sdlc:ci-failed` once CI ends |
| `sdlc-ci-fix` | `sdlc:ci-failed` | Reads the logs, decides real failure vs flaky, pushes a fix | Back to CI; cap 3 |
| `sdlc-review` | `sdlc:in-review` | Fresh context: checks the diff against the acceptance criteria, the spec and [code-review-rules.md](code-review-rules.md); comments, each tagged blocking or not | `sdlc:review-approved` or `sdlc:changes-requested` |
| `sdlc-rework` | `sdlc:changes-requested` | Addresses every maintainer remark and the agent review's blocking comments, pushes | Back to CI; cap 3 rounds |
| `sdlc-followups` | PR merged | Turns non-blocking comments, the PR's follow-ups list and recorded TODOs into at most 5 issues | New issues, labelled `sdlc:agent-proposed` by the orchestrator |
| `sdlc-doc-update` | PR merged with `sdlc:arch-change` | Updates `wiki/spec/` and `wiki/docs/` | A doc PR, reviewed like any other |

When a cap is reached, the item goes to `sdlc:needs-human`.

All text the stages write on GitHub (issues, proposals, PR descriptions, comments) follows [writing-style.md](writing-style.md).

## Triage rubric

1. **Concrete:** one reading only; names the behaviour, not a solution category.
2. **Small:** proxies, because agents estimate lines of code badly. At most about 5 acceptance criteria, about 3 modules touched, and one new public API element. The 500-line limit on functional code is checked afterwards on the real diff.
3. **Testable definition of done:** every acceptance criterion can become a test of behaviour. A criterion about Javadoc wording, a property value or the build setup is not a test: a proposal moves it to the issue's Context as a review note. No criterion may require a change to a maintainer-owned path (`wiki/spec/` including ADRs, `.github/`, `.sdlc/`, `.claude/`, `AGENTS.md`, `CLAUDE.md`): the implement stage cannot touch them. A proposal (rewrite or split) moves such work to Out of Scope as maintainer work instead of making it a criterion.
4. **Fits the architecture:** does not contradict `wiki/spec/`. A conflict goes to a maintainer (`sdlc:needs-human`), never to a rewrite.

A failed criterion gives the matching verdict and `sdlc:triage/*` label: 1 → `ambiguous`, 2 → `too-big`, 3 → `no-dod`, 4 → `conflicts-architecture`.

When several criteria fail, the verdict is the first match in this order: `conflicts-architecture`, `too-big`, then `ambiguous` or `no-dod`. List every failure in `reasons`.

For `ready` and `conflicts-architecture`, `proposal.kind` is `none`.

A `questions` proposal lists each ambiguity with checkbox options and an `Other:` line. The maintainer answers in the proposal comment itself: tick one box per ambiguity (or write after `Other:`), then add `sdlc:proposal-approved`. Ticking boxes and writing after `Other:` keep the approval valid; any other edit to the comment voids it.

## Stage outputs

### Triage

```json
{
  "stage": "triage",
  "issue": 123,
  "verdict": "ready | ambiguous | too-big | no-dod | conflicts-architecture",
  "reasons": ["Criterion 2 can be read two ways: ..."],
  "proposal": {
    "kind": "rewrite | questions | split | none",
    "body": "proposed issue text, questions, or one entry per sub-issue"
  },
  "conflicts": [{"doc": "wiki/spec/adr/0002-virtual-threads-instead-of-mutiny.md", "why": "..."}]
}
```

### Other stages

Agents of these stages do their own Git and GitHub work (push, open the PR, create follow-up issues) but never change `sdlc:` labels. They end with:

```json
{"stage": "implement", "issue": 123, "pr": 45}
{"stage": "implement", "issue": 123, "blocked": "why it stopped"}
{"stage": "apply-proposal", "issue": 123}
{"stage": "apply-proposal", "issue": 123, "issues": [124, 125]}
{"stage": "ci-fix | rework | doc-update", "pr": 45}
{"stage": "ci-fix", "pr": 45, "blocked": "why"}
{"stage": "followups", "pr": 45, "issues": [101, 102]}
```

### Review

```json
{
  "stage": "review",
  "pr": 45,
  "verdict": "approve | changes",
  "criteria": [{"id": "AC1", "met": true, "evidence": "FooTest#rejectsEmpty"}],
  "focus": [{"group": "Threading", "status": "checked | n/a", "evidence": "what was looked at, or why it does not apply"}],
  "comments": [{"path": "src/...", "line": 42, "blocking": true, "body": "..."}],
  "tests_first": true
}
```

## Orchestrator

[`orchestrator/`](orchestrator) is a Quarkus command-line app that decides what runs next. Agents do the work in each stage; the routing is plain code in [`Pipeline.java`](orchestrator/src/main/java/org/acme/sdlc/Pipeline.java), unit-tested without any agent. It is not part of the root build or CI.

```shell
sdlc status                 # every issue and PR in the pipeline, by state
sdlc next                   # what would run next, and why; runs nothing
sdlc run <number> <stage>   # run one stage for one item, then stop
sdlc loop                   # run what next picks until only items waiting on a human or CI are left, then report
sdlc loop --parallel 3      # the same, with up to three stages running at once on different items
```

From the repository root, `just status`, `just next`, `just run <number> <stage>` and `just loop` call the binary in `.sdlc/orchestrator/target/`; `next` ends with the command for the first item. Run it from the repository: it uses `gh` with the repository's default remote. `run` refuses a stage that `next` would not pick for that item.

`loop` runs the first item `next` lists, reloads, and repeats until nothing is runnable. It then prints what ran (item, stage, result) and every pending item with its link and what a human must do: review the proposal, review and merge the PR, decide on a `sdlc:needs-human` item (with the escalation reason), or nothing while CI runs. A stage that leaves its item's labels and counters unchanged is not run again in the same loop; the report lists the item as stuck.

`loop --parallel N` (`just loop --parallel N`) runs up to N stages at once, each in its own isx instance, never two on the same item, and plans again each time one ends. The default is 1: one stage at a time, as before. Each command's standard error is printed when the command ends, so the output of parallel runs does not interleave.

Every `gh` call that fails for a transient reason (a network error such as a TLS handshake timeout, a GitHub 5xx, a rate limit) is retried after 5 s, 15 s, 45 s and 90 s before it fails. A real error, such as a 404, fails at once. A new comment is retried only when the request never reached GitHub, so a retry cannot post it twice.

`next` and `loop` load items in parallel (8 `gh` processes at once). Between passes, `loop` reloads only the items whose `updatedAt` changed, plus every open PR, because CI results do not change `updatedAt`. Merged PRs on which nothing will run again are remembered in `~/.sdlc/finished-prs.txt` with their `updatedAt` and are skipped until they change. Delete the file to plan them all again. A stale plan cannot run the wrong stage, because `run` reloads its item and refuses a stage that is no longer eligible.

`just loop` keeps the last report in `~/.sdlc/last-loop.txt`. To get it on your phone, install the [ntfy](https://ntfy.sh) app, subscribe to a topic and set `SDLC_NTFY_TOPIC` to its name. Anyone who knows the topic name can read it on ntfy.sh, so pick a hard-to-guess one.

Build and install (needs Mandrel or GraalVM for Java 25):

```shell
cd .sdlc/orchestrator
mvn verify                                    # unit tests
GRAALVM_HOME=<mandrel-25> mvn package -Dnative   # or `just build` from the repository root
```

How it works:

- Each agent stage runs `/sdlc-<stage> <number>` with `claude -p --output-format stream-json` in a fresh isx instance branched from `tpl-acme-insurance`, then destroys it. The orchestrator reads the last JSON object with a `stage` field across all the agent's messages, not only the last one, and applies labels and comments from it. A run that ends in error (for example `error_max_turns`) goes to `sdlc:needs-human` with that reason.
- `ci` and `escalate` are plain-code stages: `ci` moves a PR from `sdlc:in-progress` to `sdlc:in-review` or `sdlc:ci-failed` once its checks end; `escalate` sets `sdlc:needs-human`.
- Entry gate: an issue is picked up only if a maintainer added `sdlc:needs-triage` at some point. The orchestrator itself sets it again after `apply-proposal`, except after a split.
- Split: the parent leaves the pipeline and stays open as a tracking issue. A maintainer admits each sub-issue and closes the parent at the end. A split that reports no sub-issue goes to `sdlc:needs-human`.
- Dependencies: a `sdlc:ready` issue waits until every issue named under `### Depends on` (or on a `Depends on:` line) is closed. A split parent also counts as done once all its sub-issues are closed. Triage does not wait.
- `sdlc:proposal-approved` and `sdlc:arch-change` count only when the last one to add them is a maintainer; `run` removes such a label otherwise, with a comment.
- The proposal comment starts with `<!-- sdlc:proposal sha=... -->`, a hash of its content. An edit, or an approval older than the proposal, voids the approval.
- Caps and run-once stages are counted in a hidden `<!-- sdlc:counters ... -->` comment on the PR.
- To send an approved PR back, a maintainer reviews it on GitHub (Request changes) and swaps `sdlc:review-approved` for `sdlc:changes-requested`.
- The review is posted as one PR comment. An `approve` verdict with a blocking comment or an unmet criterion becomes `sdlc:changes-requested`. The comment lists the focus points the agent reports. An approval goes to `sdlc:needs-human` when the transcript does not show that the agent read [code-review-rules.md](code-review-rules.md) in full: rework cannot fix that. To review again, a maintainer swaps `sdlc:needs-human` for `sdlc:in-review`.
- `@wintermute-mind` (`sdlc.mention`) is mentioned when an item reaches `sdlc:needs-human` or `sdlc:review-approved`.
- Run log: one tab-separated line per run (time, item, stage, duration, cost, outcome) in `~/.sdlc/runs.log`.
- Each agent's raw transcript (one JSON event per line) is kept in `~/.sdlc/runs/<instance>.json`; the escalation comment names the file when a run fails.
- `run` refuses an agent stage whose `.claude/skills/sdlc-<stage>/SKILL.md` is missing on the default branch, before starting any instance.

Settings are in [`application.properties`](orchestrator/src/main/resources/application.properties) (`sdlc.maintainers`, `sdlc.mention`, `sdlc.template`, `sdlc.stage-timeout`, `sdlc.run-log`); override them with environment variables such as `SDLC_MAINTAINERS`.

## Project board

The [Acme Kanban](https://github.com/orgs/acme-insurance/projects/1) project shows the pipeline. Its Status column follows the state label; the labels stay the source of truth, so moving a card by hand changes nothing in the pipeline.

| Status | Label |
|--------|-------|
| Backlog | no state label (including `sdlc:agent-proposed`) |
| Triage | `sdlc:needs-triage` |
| Proposal pending 👤 | `sdlc:proposal-pending` |
| Ready | `sdlc:ready` |
| In progress | `sdlc:in-progress` |
| CI failed | `sdlc:ci-failed` |
| Agent review | `sdlc:in-review` |
| Rework | `sdlc:changes-requested` |
| Maintainer review 👤 | `sdlc:review-approved` |
| Needs human 👤 | `sdlc:needs-human` |
| Done | closed or merged |

The [`SDLC project board`](../.github/workflows/sdlc-project-board.yml) workflow runs [`project-board/sync-status.sh`](project-board/sync-status.sh) on every label, open, close and merge event, adding the item to the project if needed. Run it by hand (workflow_dispatch) to resync every open issue and PR. It needs the repository secret `SDLC_PROJECT_TOKEN`: a fine-grained token of neuromancer-mind with *Organization → Projects: Read and write* on acme-insurance. The mapping lives in the script; keep it in step with [create-labels.sh](create-labels.sh) and the option names of the Status field.

The project's own workflows add open issues and PRs and set Done on close and merge. "Item added to project" and "Pull request linked to issue" are off, because they would overwrite the Status set from the labels. The "Needs me" view lists the 👤 columns.
