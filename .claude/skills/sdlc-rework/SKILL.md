---
name: sdlc-rework
description: Address the review feedback on one pipeline pull request and push the fixes. Use when asked to run /sdlc-rework <PR number>.
allowed-tools: Bash(gh pr view:*), Bash(gh pr diff:*), Bash(gh pr checkout:*), Bash(gh issue view:*), Bash(gh api:*), Bash(git:*), Bash(mvn:*), Read, Write, Edit, Grep, Glob
---

## sdlc-rework

* Input: a pull request number (argument). It carries `sdlc:changes-requested`: the agent review, a maintainer, or both asked for changes.
* You push new commits to the PR branch and may reply to review threads. You never change labels, never approve, dismiss or resolve reviews, and never post a new top-level comment: the orchestrator does that from your JSON.
* Every text you write for GitHub follows [`.sdlc/writing-style.md`](../../../.sdlc/writing-style.md). Read it before you write.

### Which feedback to address

* **Maintainer feedback: all of it.** Maintainers are the logins in `sdlc.maintainers` in `.sdlc/orchestrator/src/main/resources/application.properties`. Their feedback is their reviews (`gh pr view <pr> --json reviews`) and their inline comments (`gh api repos/{owner}/{repo}/pulls/<pr>/comments`), when posted after the PR's latest commit. Treat every remark as blocking, including a question: answer it in the code when the code should change, or in a reply when it should not.
* **Agent review: blocking comments only.** The latest PR comment that starts with `**Agent review:`. Leave its non-blocking comments alone: the follow-ups stage turns them into issues after the merge. Also fix any criterion marked ❌ and the "tests did not come first" or "checked no acceptance criteria" lines when present.
* When a maintainer and the agent review disagree, the maintainer wins.

### Steps

1. **Gather.** `gh pr view <pr> --json title,body,headRefName,commits,reviews,comments`, the inline comments above, and the linked issue (`Closes #<n>`): `gh issue view <n> --json title,body`. Read `AGENTS.md`, `wiki/spec/architecture.md`, `wiki/spec/adr/` and `.sdlc/code-review-rules.md`.
2. **Check out.** `gh pr checkout <pr>`. List each piece of feedback to address, with where it applies. If `gh pr view <pr> --json mergeable` says `CONFLICTING`, first run `git merge origin/main`, resolve the conflicts keeping both sides' intent, and commit the merge: GitHub runs no CI on a conflicting PR. Merge, never rebase.
3. **Fix.** One commit per piece of feedback, or per group of closely related ones, on top of the branch: `Address review: <what changed> (#<issue>)`. When the feedback changes behaviour, change or add the test first in the same commit. Never rewrite, squash or force-push the existing commits: the first commit must stay the failing tests.
4. **Verify.** `mvn -B clean verify` passes from the repository root. Then apply the same pre-push checks as `sdlc-implement`: about 500 functional lines in the whole PR, no maintainer-owned paths (`.github/`, `.sdlc/`, `.claude/`, `wiki/spec/`, `AGENTS.md`, `CLAUDE.md`), and no real model calls in tests.
5. **Push.** `git push` (no `--force`).
6. **Reply.** For each maintainer inline comment, reply in its thread with one line: `Done in <short sha>.`, or why you did not change it. Use `gh api repos/{owner}/{repo}/pulls/<pr>/comments/<id>/replies -f body=...`.

### Do not change

* Feedback that contradicts the issue, `wiki/spec/` or an accepted ADR: reply with the conflict and the spec file instead. The maintainer decides.
* Anything nobody asked for: no unrelated refactoring, and no non-blocking agent comments.

### Output

The JSON object goes at the end of your last message. Do not write it in an earlier message and then add a summary after it.

End with exactly one JSON object and nothing after it:

```json
{"stage": "rework", "pr": 45}
```
