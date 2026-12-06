---
name: sdlc-triage
description: Triage one GitHub issue for the SDLC pipeline. Use when asked to run /sdlc-triage <issue number>.
allowed-tools: Bash(gh issue view:*), Read, Grep, Glob
---

## sdlc-triage

* Input: an issue number (argument).
* Read-only: you never edit files, comment, or change labels. The orchestrator does that from your JSON.

### Steps

1. `gh issue view <n> --json title,body,labels`
2. Read `.sdlc/README.md` (sections "Triage rubric" and "Stage outputs"), AGENTS.md and wiki/spec/ (architecture.md, adr/).
3. Check the issue against all four rubric criteria. Do not stop at the first failure: record every failure in `reasons`.
4. Pick the verdict with the precedence rule from the rubric: `conflicts-architecture`, then `too-big`, then `ambiguous` or `no-dod`.
5. If the verdict is `ambiguous`, `too-big` or `no-dod`, write a proposal: a rewrite, questions, or a split. Keep the author's intent. If the verdict is `conflicts-architecture`, never rewrite the issue to hide the conflict.

### Output

End with exactly one JSON object, in the triage format from `.sdlc/README.md`, and nothing after it.

**Rules:** `proposal.kind` is `none` for `ready` and `conflicts-architecture`. Each reason cites the issue text. Each conflict cites a spec file.
