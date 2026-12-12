---
name: sdlc-triage
description: Triage one GitHub issue for the SDLC pipeline. Use when asked to run /sdlc-triage <issue number>.
allowed-tools: Bash(gh issue view:*), Read, Grep, Glob
---

## sdlc-triage

* Input: an issue number (argument).
* Read-only: you never edit files, comment, or change labels. The orchestrator does that from your JSON.
* Every text you write for GitHub follows [`.sdlc/writing-style.md`](../../../.sdlc/writing-style.md). Read it before you write.

### Steps

1. `gh issue view <n> --json title,body,labels`
2. Read `.sdlc/README.md` (sections "Triage rubric" and "Stage outputs"), AGENTS.md and wiki/spec/ (architecture.md, adr/).
3. Check the issue against all four rubric criteria. Do not stop at the first failure: record every failure in `reasons`.
4. Pick the verdict with the precedence rule from the rubric: `conflicts-architecture`, then `too-big`, then `ambiguous` or `no-dod`.
5. If the verdict is `ambiguous`, `too-big` or `no-dod`, write a proposal: a rewrite, questions, or a split. Keep the author's intent. If the verdict is `conflicts-architecture`, never rewrite the issue to hide the conflict.

### Questions format

When `proposal.kind` is `questions`, write `proposal.body` so the maintainer can answer by ticking boxes. One section per ambiguity, recommended option first, always an `Other:` line last:

```markdown
#### Ambiguity 1: <short title>

<What is unclear, citing the issue text.>

- [ ] <Option one> (recommended)
- [ ] <Option two>
- [ ] Other: (write the decision here)
```

Each option is a complete decision that can be copied into the issue as is. Do not use task-list boxes anywhere else in the proposal: the orchestrator ignores ticks and text after `Other:` when it checks the proposal is unchanged.

### Output

The JSON object goes at the end of your last message. Do not write it in an earlier message and then add a summary after it.

End with exactly one JSON object, in the triage format from `.sdlc/README.md`, and nothing after it.

**Rules:** `proposal.kind` is `none` for `ready` and `conflicts-architecture`. Each reason cites the issue text. Each conflict cites a spec file.
