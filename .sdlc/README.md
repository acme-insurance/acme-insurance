# AI SDLC

Issues and pull requests move through stages driven by `sdlc:` labels. Each stage is run by an agent.

The labels, and what each one means, are defined in [create-labels.sh](create-labels.sh). That script is the source of truth: run it to create or update the labels on the repository.

## Stages

| Stage | Runs on | Does | Ends in |
|-------|---------|------|---------|
| `sdlc-triage` | `sdlc:needs-triage` | Checks the issue against the [triage rubric](#triage-rubric); writes a proposal when it fails | `sdlc:ready`, `sdlc:proposal-pending`, or `sdlc:needs-human` (architecture conflict) |
| `sdlc-apply-proposal` | `sdlc:proposal-approved`, added by a maintainer | Rewrites the issue body or creates the sub-issues | `sdlc:needs-triage` again, so the result is re-checked |
| `sdlc-implement` | `sdlc:ready` | Explores, plans, pushes `sdlc/<n>-<slug>` with commit 1 = failing tests, commit 2 = code, opens the PR | `sdlc:in-progress`, then `sdlc:in-review` or `sdlc:ci-failed` once CI ends |
| `sdlc-ci-fix` | `sdlc:ci-failed` | Reads the logs, decides real failure vs flaky, pushes a fix | Back to CI; cap 3 |
| `sdlc-review` | `sdlc:in-review` | Fresh context: checks the diff against the acceptance criteria, the spec and [code-review-rules.md](code-review-rules.md); comments, each tagged blocking or not | `sdlc:review-approved` or `sdlc:changes-requested` |
| `sdlc-rework` | `sdlc:changes-requested` | Addresses blocking comments only, pushes | Back to CI; cap 3 rounds |
| `sdlc-followups` | PR merged | Turns non-blocking comments and recorded TODOs into issues | New issues labelled `sdlc:agent-proposed` |
| `sdlc-doc-update` | PR merged with `sdlc:arch-change` | Updates `wiki/spec/` and `wiki/docs/` | A doc PR, reviewed like any other |

When a cap is reached, the item goes to `sdlc:needs-human`.

## Triage rubric

1. **Concrete:** one reading only; names the behaviour, not a solution category.
2. **Small:** proxies, because agents estimate lines of code badly. At most about 5 acceptance criteria, about 3 modules touched, and one new public API element. The 500-line limit on functional code is checked afterwards on the real diff.
3. **Testable definition of done:** every acceptance criterion can become a test.
4. **Fits the architecture:** does not contradict `wiki/spec/`. A conflict goes to a maintainer (`sdlc:needs-human`), never to a rewrite.

A failed criterion gives the matching verdict and `sdlc:triage/*` label: 1 → `ambiguous`, 2 → `too-big`, 3 → `no-dod`, 4 → `conflicts-architecture`.

When several criteria fail, the verdict is the first match in this order: `conflicts-architecture`, `too-big`, then `ambiguous` or `no-dod`. List every failure in `reasons`.

For `ready` and `conflicts-architecture`, `proposal.kind` is `none`.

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

### Review

```json
{
  "stage": "review",
  "pr": 45,
  "verdict": "approve | changes",
  "criteria": [{"id": "AC1", "met": true, "evidence": "FooTest#rejectsEmpty"}],
  "comments": [{"path": "src/...", "line": 42, "blocking": true, "body": "..."}],
  "tests_first": true
}
```
